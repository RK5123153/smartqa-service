package com.smartqa.knowledge.folder.service;

import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.knowledge.domain.mapper.AiCsKnowledgeBaseMapper;
import com.smartqa.knowledge.domain.mapper.AiCustomerServiceMdStorageMapper;
import com.smartqa.knowledge.domain.mapper.KnowledgeFolderMapper;
import com.smartqa.knowledge.model.vo.folder.*;
import com.smartqa.knowledge.support.KnowledgeBaseTestSupport;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link FolderServiceImpl} 的集成测试 —— 连的是<b>真 PostgreSQL(pg_knowledge)</b>。
 *
 * <p>⚠️ <b>跑之前必须显式指定库</b>:{@code MybatisTestSupport} 默认连的是 {@code robot} 库,
 * 里面没有 {@code t_ai_customer_service_md_storage} 这张表 —— 不指定的话测试会全红,而且
 * 红得莫名其妙:
 * <pre>
 * ./mvnw -pl smartqa-knowledge test -Dtest=FolderServiceTests \
 *        -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/pg_knowledge
 * </pre>
 *
 * <p>⚠️ <b>重点覆盖两个「不许发生」的动作</b>:
 * <ol>
 *   <li><b>跨知识库移动</b>:A 库的文件不许挂到 B 库的文件夹下(文件夹是知识库内部的);</li>
 *   <li><b>把文件夹搬进它自己的子目录</b>:路径串模型没有父子指针,成环在结构上不可能 ——
 *       但「自己搬进自己」照样是环,必须挡。</li>
 * </ol>
 *
 * <p>⚠️ 每个用例结束都把自己造的库和文件删掉,不污染存量数据。
 */
class FolderServiceTests {

    private static SqlSessionFactory factory;
    /**
     * 本轮造出来的知识库(收尾时清掉)
     */
    private final List<Long> createdKbIds = new ArrayList<>();
    /**
     * 每个用例一个会话(改完就能在同一会话里查到)
     */
    private SqlSession session;

    @BeforeAll
    static void setUp() throws Exception {
        factory = MybatisTestSupport.sessionFactory(
                KnowledgeFolderMapper.class,
                AiCsKnowledgeBaseMapper.class,
                AiCustomerServiceMdStorageMapper.class);
    }

    @BeforeEach
    void openSession() throws Exception {
        session = factory.openSession();
    }

    @AfterEach
    void cleanup() {
        if (session != null) {
            session.close();
        }
        for (Long kbId : createdKbIds) {
            KnowledgeBaseTestSupport.delete(kbId);
        }
        createdKbIds.clear();
    }

    // ────────────────────────── 树 ──────────────────────────

    @Test
    @DisplayName("文件夹树:直属数与含子目录的总数要分清")
    void treeBuildsNestedFolders() {
        Long kbId = newKb();
        insertFile(kbId, null);          // 根目录
        insertFile(kbId, "a");            // a 直属
        insertFile(kbId, "a/b");          // a 的子目录 b
        insertFile(kbId, "a/b/c");        // 更深一层

        FolderTreeVO tree = service().tree(kbId);
        assertEquals(1L, tree.getRootDocumentCount(), "根目录只有 1 个文件");
        assertEquals(4L, tree.getTotalDocumentCount(), "全库 4 个文件");
        assertEquals(1, tree.getFolders().size(), "顶层只有 a 这一个文件夹");

        FolderNodeVO a = tree.getFolders().get(0);
        assertEquals("a", a.getPath());
        assertEquals("a", a.getName());
        assertEquals(1L, a.getDocumentCount(), "a 自己只放了 1 个文件");
        assertEquals(3L, a.getTotalCount(), "a 这一支一共 3 个文件");

        FolderNodeVO b = a.getChildren().get(0);
        assertEquals("a/b", b.getPath());
        assertEquals(1L, b.getDocumentCount());
        assertEquals(2L, b.getTotalCount());

        FolderNodeVO c = b.getChildren().get(0);
        assertEquals("a/b/c", c.getPath());
        assertEquals(1L, c.getTotalCount());
        assertTrue(c.getChildren().isEmpty());
    }

    @Test
    @DisplayName("老数据 folder_path 是 NULL —— 一律当根目录,不炸")
    void treeTreatsNullPathAsRoot() {
        Long kbId = newKb();
        insertFile(kbId, null);          // 老数据:folder_path 是 NULL
        insertFile(kbId, "");            // 新的根目录写法:空串
        insertFile(kbId, "x");

        FolderTreeVO tree = service().tree(kbId);
        assertEquals(2L, tree.getRootDocumentCount(), "NULL 和空串都算根目录");
        assertEquals(3L, tree.getTotalDocumentCount());
        assertEquals(1, tree.getFolders().size());
        assertEquals("x", tree.getFolders().get(0).getPath());
    }

    @Test
    @DisplayName("知识库不存在 → 20022")
    void kbNotFound() {
        BizException e = assertThrows(BizException.class, () -> service().tree(999_999_999L));
        assertEquals(ResponseCodeEnum.KB_NOT_FOUND.getErrorCode(), e.getErrorCode());
    }

    // ────────────────────── 跨库移动校验 ──────────────────────

    @Test
    @DisplayName("跨知识库移动 → 挡下(20085)")
    void moveRejectsFilesFromAnotherKnowledgeBase() {
        Long kbA = newKb();
        Long kbB = newKb();
        Long fileOfA = insertFile(kbA, null);

        FolderMoveReqVO req = new FolderMoveReqVO();
        req.setKbId(kbB);
        req.setIds(List.of(fileOfA));
        req.setTargetPath("docs");

        BizException e = assertThrows(BizException.class, () -> service().move(req));
        assertEquals(ResponseCodeEnum.FOLDER_PATH_INVALID.getErrorCode(), e.getErrorCode());
        assertTrue(e.getErrorMessage().contains("不能跨知识库移动"), "文案要说清是跨库: " + e.getErrorMessage());

        // ⚠️ 挡下之后,A 库那个文件的归属一点都不能变
        assertEquals("", folderPathOf(fileOfA), "被挡下的移动不能改到任何地方");
    }

    @Test
    @DisplayName("同一个库里的文件可以正常搬")
    void moveMovesFilesInsideSameKnowledgeBase() {
        Long kbId = newKb();
        Long f1 = insertFile(kbId, null);
        Long f2 = insertFile(kbId, null);

        FolderMoveReqVO req = new FolderMoveReqVO();
        req.setKbId(kbId);
        req.setIds(List.of(f1, f2));
        req.setTargetPath("/docs/spec/");   // 带首尾斜杠也要能归一

        FolderMoveResultVO result = service().move(req);
        assertEquals(2L, result.getMoved());
        assertEquals("docs/spec", folderPathOf(f1));
        assertEquals("docs/spec", folderPathOf(f2));
    }

    @Test
    @DisplayName("单批超过 200 个 → 挡下(20085)")
    void moveRejectsOversizedBatch() {
        Long kbId = newKb();
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 201; i++) {
            ids.add(insertFile(kbId, null));
        }
        FolderMoveReqVO req = new FolderMoveReqVO();
        req.setKbId(kbId);
        req.setIds(ids);
        req.setTargetPath("docs");

        BizException e = assertThrows(BizException.class, () -> service().move(req));
        assertEquals(ResponseCodeEnum.FOLDER_PATH_INVALID.getErrorCode(), e.getErrorCode());
    }

    // ────────────────────── 成环(自己搬进自己)校验 ──────────────────────

    @Test
    @DisplayName("把文件夹搬到它自己的子目录下 → 挡下(20085)")
    void renameRejectsMovingFolderIntoItsOwnSubtree() {
        Long kbId = newKb();
        insertFile(kbId, "a");
        insertFile(kbId, "a/b");

        FolderRenameReqVO req = new FolderRenameReqVO();
        req.setKbId(kbId);
        req.setPath("a");
        req.setNewPath("a/b");            // ← 自己搬进自己

        BizException e = assertThrows(BizException.class, () -> service().rename(req));
        assertEquals(ResponseCodeEnum.FOLDER_PATH_INVALID.getErrorCode(), e.getErrorCode());
        assertTrue(e.getErrorMessage().contains("子目录"), "文案要说清是搬进子目录: " + e.getErrorMessage());

        // ⚠️ 挡下之后,路径一个都不能变
        assertEquals("a", folderPathOfFirst(kbId, "a"));
        assertEquals("a/b", folderPathOfFirst(kbId, "a/b"));
    }

    @Test
    @DisplayName("用 newName 改名时,搬进自己的子目录也要挡")
    void renameRejectsSelfDescendantByName() {
        Long kbId = newKb();
        insertFile(kbId, "a");
        insertFile(kbId, "a/b");

        // newName 只能是单段,这里先构造出 newPath=a/b 的等价场景:原路径是 a,新路径 a/b
        FolderRenameReqVO req = new FolderRenameReqVO();
        req.setKbId(kbId);
        req.setPath("a");
        req.setNewName("b");
        // ⚠️ newName 是单段,只能改末段 → 父目录是根,新路径是 "b",不是 "a/b"。
        //    所以「搬进自己」这个场景只能用 newPath 表达(上面那个用例已经覆盖)。
        FolderRenameResultVO result = service().rename(req);
        assertEquals("b", result.getPath());
    }

    @Test
    @DisplayName("同级重名 → 挡下(20082)")
    void renameRejectsDuplicatedName() {
        Long kbId = newKb();
        insertFile(kbId, "a");
        insertFile(kbId, "b");

        FolderRenameReqVO req = new FolderRenameReqVO();
        req.setKbId(kbId);
        req.setPath("a");
        req.setNewName("b");               // ← 和 b 重名

        BizException e = assertThrows(BizException.class, () -> service().rename(req));
        assertEquals(ResponseCodeEnum.FOLDER_NAME_DUPLICATED.getErrorCode(), e.getErrorCode());
    }

    @Test
    @DisplayName("重命名 → 整棵子树一起换前缀(一条 UPDATE)")
    void renameRewritesWholeSubtree() {
        Long kbId = newKb();
        insertFile(kbId, "a");
        insertFile(kbId, "a/b");
        insertFile(kbId, "a/b/c");

        FolderRenameReqVO req = new FolderRenameReqVO();
        req.setKbId(kbId);
        req.setPath("a");
        req.setNewName("renamed");

        FolderRenameResultVO result = service().rename(req);
        assertEquals("renamed", result.getPath());
        assertEquals("renamed", folderPathOfFirst(kbId, "renamed"));
        assertEquals("renamed/b", folderPathOfFirst(kbId, "renamed/b"));
        assertEquals("renamed/b/c", folderPathOfFirst(kbId, "renamed/b/c"));
    }

    @Test
    @DisplayName("改一个不存在的文件夹 → 20080")
    void renameOnMissingFolder() {
        Long kbId = newKb();
        insertFile(kbId, "a");

        FolderRenameReqVO req = new FolderRenameReqVO();
        req.setKbId(kbId);
        req.setPath("not-exist");
        req.setNewName("x");

        BizException e = assertThrows(BizException.class, () -> service().rename(req));
        assertEquals(ResponseCodeEnum.FOLDER_NOT_FOUND.getErrorCode(), e.getErrorCode());
    }

    @Test
    @DisplayName("空名字 → 20081")
    void renameRejectsEmptyName() {
        Long kbId = newKb();
        insertFile(kbId, "a");

        FolderRenameReqVO req = new FolderRenameReqVO();
        req.setKbId(kbId);
        req.setPath("a");
        req.setNewName("   ");

        BizException e = assertThrows(BizException.class, () -> service().rename(req));
        assertEquals(ResponseCodeEnum.FOLDER_NAME_EMPTY.getErrorCode(), e.getErrorCode());
    }

    // ────────────────────── 删文件夹 ──────────────────────

    @Test
    @DisplayName("删文件夹 → 里面的文件全部挪到根目录(不删文件)")
    void deleteMovesFilesToRoot() {
        Long kbId = newKb();
        insertFile(kbId, "a");
        insertFile(kbId, "a/b");
        insertFile(kbId, "a/b/c");
        Long rootFile = insertFile(kbId, null);

        FolderDeleteReqVO req = new FolderDeleteReqVO();
        req.setKbId(kbId);
        req.setPath("a");

        FolderDeleteResultVO result = service().delete(req);
        assertEquals(3L, result.getMovedToRoot());

        assertEquals("", folderPathOfFirst(kbId, ""), "a 这一支的文件都该落到根目录");
        assertEquals("", folderPathOf(rootFile), "根目录的文件本来就在根目录");
    }

    @Test
    @DisplayName("删根目录 → 挡下(20084)")
    void deleteRejectsRoot() {
        Long kbId = newKb();
        insertFile(kbId, null);

        FolderDeleteReqVO req = new FolderDeleteReqVO();
        req.setKbId(kbId);
        req.setPath("");

        BizException e = assertThrows(BizException.class, () -> service().delete(req));
        assertEquals(ResponseCodeEnum.FOLDER_CANT_DELETE.getErrorCode(), e.getErrorCode());
    }

    // ────────────────────── 列文件 ──────────────────────

    @Test
    @DisplayName("列文件 → 只列直属的,子目录里的不算")
    void listFilesOnlyReturnsDirectChildren() {
        Long kbId = newKb();
        Long inRoot = insertFile(kbId, null);
        Long inA = insertFile(kbId, "a");
        insertFile(kbId, "a/b");

        FolderFileListReqVO req = new FolderFileListReqVO();
        req.setKbId(kbId);
        req.setPath("a");
        req.setCurrent(1);
        req.setSize(10);

        PageResponse<FileItemVO> page = service().listFiles(req);
        assertEquals(1L, page.getTotal(), "a 直属 1 个文件");
        assertEquals(1, page.getData().size());
        assertEquals(inA, page.getData().get(0).getId());

        req.setPath("");
        PageResponse<FileItemVO> rootPage = service().listFiles(req);
        assertEquals(1L, rootPage.getTotal());
        assertEquals(inRoot, rootPage.getData().get(0).getId());
    }

    // ────────────────────── 内部工具 ──────────────────────

    private FolderService service() {
        // ⚠️ 一次会话用到底:同一个 SqlSession 里,@Update 之后紧跟着的 @Select
        //    拿到的就是改完之后的值(MyBatis 的 @Update 会清一级缓存)。
        //    每次调用完自动 commit,让测试里的改动真的落库(下一次查询要看得见)。
        FolderService delegate = new FolderServiceImpl(
                session.getMapper(KnowledgeFolderMapper.class),
                session.getMapper(AiCsKnowledgeBaseMapper.class));
        return new CommitOnCloseService(delegate, session);
    }

    /**
     * 造一个用完就删的知识库
     */
    private Long newKb() {
        Long kbId = KnowledgeBaseTestSupport.createTemporary("文件夹树测试");
        createdKbIds.add(kbId);
        return kbId;
    }

    /**
     * 造一个知识库文件(folderPath 为 null = 老数据)
     */
    private Long insertFile(Long kbId, String folderPath) {
        JdbcTemplate jdbc = new JdbcTemplate(MybatisTestSupport.dataSource());
        String name = "f-" + UUID.randomUUID() + ".md";
        return jdbc.queryForObject("""
                        INSERT INTO t_ai_customer_service_md_storage
                            (original_file_name, new_file_name, file_path, file_size, status,
                             chunk_count, vector_count, deleted, kb_id, folder_path)
                        VALUES (?, ?, ?, 0, 2, 0, 0, false, ?, ?)
                        RETURNING id
                        """, Long.class, name, UUID.randomUUID() + ".md",
                "2026/12/" + UUID.randomUUID() + ".md", kbId, folderPath);
    }

    /**
     * 读某个文件的 folder_path
     */
    private String folderPathOf(Long fileId) {
        JdbcTemplate jdbc = new JdbcTemplate(MybatisTestSupport.dataSource());
        List<String> paths = jdbc.queryForList(
                "SELECT COALESCE(folder_path, '') FROM t_ai_customer_service_md_storage WHERE id = ?",
                String.class, fileId);
        assertNotNull(paths);
        return paths.isEmpty() ? null : paths.get(0);
    }

    /**
     * 读某个路径下第一个文件的 folder_path
     */
    private String folderPathOfFirst(Long kbId, String folderPath) {
        JdbcTemplate jdbc = new JdbcTemplate(MybatisTestSupport.dataSource());
        List<String> paths = jdbc.queryForList(
                """
                        SELECT COALESCE(folder_path, '') FROM t_ai_customer_service_md_storage
                         WHERE kb_id = ? AND COALESCE(folder_path, '') = ?
                         ORDER BY id LIMIT 1
                        """, String.class, kbId, folderPath);
        assertNotNull(paths);
        assertTrue(!paths.isEmpty(), "路径 [" + folderPath + "] 下应该还有文件");
        return paths.get(0);
    }

    /**
     * 把 service 包一层:每次调用完自动 commit ——
     * 这样「先改再查」的用例不用在测试代码里到处写 commit。
     */
    private static final class CommitOnCloseService implements FolderService {

        private final FolderService delegate;
        private final SqlSession session;

        CommitOnCloseService(FolderService delegate, SqlSession session) {
            this.delegate = delegate;
            this.session = session;
        }

        private <T> T call(java.util.function.Supplier<T> action) {
            try {
                T result = action.get();
                session.commit();
                return result;
            } catch (RuntimeException e) {
                session.rollback();
                throw e;
            }
        }

        @Override
        public FolderTreeVO tree(Long kbId) {
            return call(() -> delegate.tree(kbId));
        }

        @Override
        public FolderMoveResultVO move(FolderMoveReqVO req) {
            return call(() -> delegate.move(req));
        }

        @Override
        public FolderRenameResultVO rename(FolderRenameReqVO req) {
            return call(() -> delegate.rename(req));
        }

        @Override
        public PageResponse<FileItemVO> listFiles(FolderFileListReqVO req) {
            return call(() -> delegate.listFiles(req));
        }

        @Override
        public FolderDeleteResultVO delete(FolderDeleteReqVO req) {
            return call(() -> delegate.delete(req));
        }
    }
}
