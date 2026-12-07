package com.smartqa.chat.artifact.service;

import com.smartqa.chat.artifact.support.ArtifactFileStore;
import com.smartqa.chat.domain.dos.AiArtifactDO;
import com.smartqa.chat.domain.mapper.AiArtifactMapper;
import com.smartqa.chat.model.vo.artifact.*;
import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.PageResponse;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 产物库服务的真库测试 —— <b>连的是真 PostgreSQL(pg_chat),不是内存库</b>。
 *
 * <p>⚠️ <b>不起 Spring 上下文</b>(本项目的单测约定):手工搭一个 {@link SqlSessionFactory}
 * 连真库,靠 {@link MybatisTestSupport}。
 *
 * <p>⚠️ <b>必须显式传库地址</b>:
 * {@code -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/pg_chat}
 * —— {@code MybatisTestSupport} 默认连的是 {@code robot} 库(里面没有 {@code t_ai_artifact},
 * 跑起来会一片红)。
 *
 * <p>⚠️ <b>测试数据用 {@code it-artifact-} 前缀</b>,每个用例结束都删掉,不污染库里的存量数据。
 */
class ArtifactServiceTests {

    /**
     * 测试数据的文件名前缀 —— 清理时按它找
     */
    private static final String TEST_PREFIX = "it-artifact-";
    private static SqlSessionFactory factory;
    @TempDir
    Path storageDir;

    private SqlSession session;

    private AiArtifactMapper mapper;

    private ArtifactServiceImpl service;

    @BeforeAll
    static void setUpFactory() throws Exception {
        factory = MybatisTestSupport.sessionFactory(AiArtifactMapper.class);
    }

    /**
     * 测试用的登录身份 —— 接线后每个入口都要身份,没有就 401。
     */
    private static final Long OWNER = 4242L;

    @BeforeEach
    void openSession() {
        AuthContext.set(new AuthPrincipal(String.valueOf(OWNER), "it-artifact", "产物测试",
                "it-jti", Instant.now(), Instant.now().plusSeconds(3600), false));
        session = factory.openSession();
        mapper = session.getMapper(AiArtifactMapper.class);
        service = new ArtifactServiceImpl(mapper, new ArtifactFileStore(storageDir.toString()));
    }

    @AfterEach
    void cleanUp() {
        AuthContext.clear();
        try {
            // ⚠️ 测试库默认是 autoCommit,rollback 没用 —— 只能显式删
            mapper.delete(new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<AiArtifactDO>()
                    .likeRight(AiArtifactDO::getFileName, TEST_PREFIX));
            session.commit();
        } finally {
            session.close();
        }
    }

    @Test
    @DisplayName("登记产物 → 列表能查到,VO 字段一一对上")
    void registerAndList() {
        String fileName = TEST_PREFIX + UUID.randomUUID() + ".md";
        AiArtifactDO row = service.register(new ArtifactService.ArtifactRegisterCommand(
                "sess-1", "会话标题", "msg-1", 0, null, fileName, "md", 12L, "2026/01/" + fileName));

        assertNotNull(row.getId(), "IdType.AUTO 应该把自增主键回填到 DO 上");
        assertEquals("md", row.getFileType());
        assertEquals(1, row.getVersionCount());

        ArtifactListReqVO req = new ArtifactListReqVO();
        req.setKeyword(TEST_PREFIX);
        req.setSize(50);
        PageResponse<ArtifactVO> page = service.list(req);

        assertEquals(1, page.getData().size(), "刚登记的产物应该在列表里");
        ArtifactVO vo = page.getData().get(0);
        assertEquals(row.getId(), vo.getId());
        assertEquals("sess-1", vo.getSessionId());
        assertEquals("会话标题", vo.getSessionTitle());
        assertEquals("msg-1", vo.getMessageId());
        assertEquals(0, vo.getIndex(), "VO 里的字段名是 index(前端不变),值是 DO 的 artifactIdx");
        assertEquals("md", vo.getFileType());
        assertEquals(12L, vo.getFileSize());
        assertEquals(1, vo.getVersionCount());
        assertNotNull(vo.getCreateTime(), "create_time 应该走数据库的 CURRENT_TIMESTAMP 默认值");
    }

    @Test
    @DisplayName("同源文件再次产出 → 新开一行;列表只展示最新一行,版本数算成 2")
    void sameSourceKeepsBothRowsAndListsLatest() {
        String fileName = TEST_PREFIX + UUID.randomUUID() + ".pdf";
        String sourcePath = "2026/01/" + fileName;

        AiArtifactDO first = service.register(new ArtifactService.ArtifactRegisterCommand(
                "sess-2", null, "msg-2", 3, null, fileName, "pdf", 100L, sourcePath));
        AiArtifactDO second = service.register(new ArtifactService.ArtifactRegisterCommand(
                "sess-2", null, "msg-2", 3, null, fileName, "pdf", 200L, sourcePath));

        assertNotEquals(first.getId(), second.getId(),
                "每次产出都要有自己的行 —— 合并到旧行的话新产出的字节永远下载不到");

        ArtifactListReqVO req = new ArtifactListReqVO();
        req.setKeyword(fileName);
        PageResponse<ArtifactVO> page = service.list(req);

        assertEquals(1, page.getTotal(), "同源的多行在列表里只算一条(最新那行)");
        ArtifactVO vo = page.getData().get(0);
        assertEquals(second.getId(), vo.getId(), "列表要展示最新那一行");
        assertEquals(200L, vo.getFileSize(), "展示的是最新一次产出的元数据,不是第一次的");
        assertEquals(2, vo.getVersionCount(), "version_count 由 SQL 按分组行数算出来");
    }

    @Test
    @DisplayName("按 id 删 → 删掉整组版本(契约 B-2:删的是这份源文件的全部版本)")
    void deleteByIdRemovesWholeVersionGroup() {
        String fileName = TEST_PREFIX + UUID.randomUUID() + ".md";
        String sourcePath = "2026/04/" + fileName;

        AiArtifactDO first = service.register(new ArtifactService.ArtifactRegisterCommand(
                "sess-4", null, "msg-4", 1, null, fileName, "md", 1L, sourcePath));
        service.register(new ArtifactService.ArtifactRegisterCommand(
                "sess-4", null, "msg-4", 1, null, fileName, "md", 2L, sourcePath));

        ArtifactDeleteReqVO req = new ArtifactDeleteReqVO();
        req.setId(first.getId());
        ArtifactDeleteResultVO result = service.delete(req);

        assertEquals(2, result.getDeleted(), "两个版本都要删掉,不然用户删完还能看到旧版本");

        ArtifactListReqVO listReq = new ArtifactListReqVO();
        listReq.setKeyword(fileName);
        assertEquals(0, service.list(listReq).getTotal());
    }

    @Test
    @DisplayName("别人的产物查不到 / 删不掉(归属过滤)")
    void othersArtifactsAreInvisible() {
        String fileName = TEST_PREFIX + UUID.randomUUID() + ".md";
        AiArtifactDO row = service.register(new ArtifactService.ArtifactRegisterCommand(
                "sess-5", null, "msg-5", 0, null, fileName, "md", 1L, "2026/05/" + fileName));

        // 换成另一个身份
        AuthContext.set(new AuthPrincipal("9999", "other", "别人",
                "other-jti", Instant.now(), Instant.now().plusSeconds(3600), false));

        ArtifactListReqVO listReq = new ArtifactListReqVO();
        listReq.setKeyword(fileName);
        assertEquals(0, service.list(listReq).getTotal(), "不该看到别人的产物");

        BizException ex = assertThrows(BizException.class,
                () -> service.content(row.getId(), null, null, null));
        assertEquals(ResponseCodeEnum.ARTIFACT_NOT_FOUND.getErrorCode(), ex.getErrorCode(),
                "归属对不上和不存在必须是同一个码,不泄漏「它存在但不属于你」");

        // ⚠️ 正向断言:切回 owner 必须能看见自己那一行。
        //    只验「别人看不到」是不够的 —— owner 压根没写进库的话,两个身份都是 0,
        //    上面的断言照样通过,「隔离」就被假绿了。这一条才真正钉住隔离性质。
        AuthContext.set(new AuthPrincipal(String.valueOf(OWNER), "it-artifact", "产物测试",
                "it-jti", Instant.now(), Instant.now().plusSeconds(3600), false));
        assertEquals(1, service.list(listReq).getTotal(), "owner 必须能看见自己登记的产物");
    }

    @Test
    @DisplayName("列表按扩展名白名单过滤(fileTypes 传的是扩展名)")
    void listFiltersByFileTypes() {
        service.register(new ArtifactService.ArtifactRegisterCommand(
                null, null, null, null, null, TEST_PREFIX + UUID.randomUUID() + ".pdf", "pdf", 1L, "a.pdf"));
        service.register(new ArtifactService.ArtifactRegisterCommand(
                null, null, null, null, null, TEST_PREFIX + UUID.randomUUID() + ".docx", "docx", 1L, "a.docx"));

        ArtifactListReqVO req = new ArtifactListReqVO();
        req.setKeyword(TEST_PREFIX);
        req.setFileTypes(List.of("pdf"));
        PageResponse<ArtifactVO> page = service.list(req);

        assertEquals(1, page.getTotal(), "只该列出 pdf 那一个");
        assertEquals("pdf", page.getData().get(0).getFileType());
        assertEquals(1, page.getPages());

        // ⚠️ count 和 list 的过滤条件必须一致 —— 总数 1、内容 1,对得上
        assertEquals(page.getTotal(), page.getData().size());
    }

    @Test
    @DisplayName("删除 → 墓碑软删(行还在,但列表里没了、再查也查不到)")
    void deleteTombstones() {
        String fileName = TEST_PREFIX + UUID.randomUUID() + ".md";
        AiArtifactDO row = service.register(new ArtifactService.ArtifactRegisterCommand(
                "sess-3", null, "msg-3", 1, null, fileName, "md", 1L, "a.md"));

        ArtifactDeleteReqVO req = new ArtifactDeleteReqVO();
        req.setId(row.getId());
        ArtifactDeleteResultVO result = service.delete(req);

        assertEquals(fileName, result.getFileName());
        assertEquals(1, result.getDeleted());

        // 行还在(墓碑),但对外一律当「不存在」
        assertNull(mapper.selectAliveById(row.getId(), OWNER), "软删之后不该再查得到");
        ArtifactListReqVO listReq = new ArtifactListReqVO();
        listReq.setKeyword(TEST_PREFIX);
        assertEquals(0, service.list(listReq).getTotal(), "软删之后不该再出现在列表里");

        // 再删一次 → 找不到
        BizException ex = assertThrows(BizException.class, () -> service.delete(req));
        assertEquals(ResponseCodeEnum.ARTIFACT_NOT_FOUND.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("下载 → 字节原样回来;字节丢了报 ARTIFACT_FILE_MISSING")
    void downloadReturnsBytes() throws Exception {
        String fileName = TEST_PREFIX + UUID.randomUUID() + ".md";
        String sourcePath = "2026/02/" + fileName;
        Path target = storageDir.resolve(sourcePath);
        Files.createDirectories(target.getParent());
        Files.writeString(target, "hello artifact", StandardCharsets.UTF_8);

        AiArtifactDO row = service.register(new ArtifactService.ArtifactRegisterCommand(
                null, null, null, null, null, fileName, "md", 15L, sourcePath));

        ArtifactService.ArtifactDownload payload = service.download(row.getId(), null, null, null);
        assertEquals(fileName, payload.fileName());
        assertArrayEquals("hello artifact".getBytes(StandardCharsets.UTF_8), payload.content());

        // 把字节删了 → 元数据在、字节没了
        Files.delete(target);
        BizException ex = assertThrows(BizException.class,
                () -> service.download(row.getId(), null, null, null));
        assertEquals(ResponseCodeEnum.ARTIFACT_FILE_MISSING.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("预览 → 文本给内容;PDF 给 null;二进制格式报 20046")
    void contentPreview() throws Exception {
        // 文本
        String mdName = TEST_PREFIX + UUID.randomUUID() + ".md";
        String mdPath = "2026/03/" + mdName;
        Files.createDirectories(storageDir.resolve(mdPath).getParent());
        Files.writeString(storageDir.resolve(mdPath), "# 标题\n正文", StandardCharsets.UTF_8);
        AiArtifactDO md = service.register(new ArtifactService.ArtifactRegisterCommand(
                null, null, null, null, null, mdName, "md", 12L, mdPath));

        ArtifactContentVO mdContent = service.content(md.getId(), null, null, null);
        assertEquals("markdown", mdContent.getFileType());
        assertTrue(mdContent.getContent().contains("正文"));

        // PDF → content 为 null(不是报错)
        String pdfName = TEST_PREFIX + UUID.randomUUID() + ".pdf";
        AiArtifactDO pdf = service.register(new ArtifactService.ArtifactRegisterCommand(
                null, null, null, null, null, pdfName, "pdf", 12L, "2026/03/" + pdfName));
        ArtifactContentVO pdfContent = service.content(pdf.getId(), null, null, null);
        assertEquals("pdf", pdfContent.getFileType());
        assertNull(pdfContent.getContent(), "PDF 是二进制,content 必须是 null");

        // docx → 暂不支持在线预览
        String docxName = TEST_PREFIX + UUID.randomUUID() + ".docx";
        AiArtifactDO docx = service.register(new ArtifactService.ArtifactRegisterCommand(
                null, null, null, null, null, docxName, "docx", 12L, "2026/03/" + docxName));
        BizException ex = assertThrows(BizException.class,
                () -> service.content(docx.getId(), null, null, null));
        assertEquals(ResponseCodeEnum.ARTIFACT_TYPE_NOT_SUPPORTED.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("按 id 查不到 → ARTIFACT_NOT_FOUND(20040)")
    void notFoundThrowsBusinessCode() {
        BizException ex = assertThrows(BizException.class,
                () -> service.content(999_999_999L, null, null, null));
        assertEquals(ResponseCodeEnum.ARTIFACT_NOT_FOUND.getErrorCode(), ex.getErrorCode());
        assertEquals("20040", ex.getErrorCode());
    }

    @Test
    @DisplayName("分类接口 → 返的是扩展名白名单")
    void categoriesAreExtensions() {
        List<String> categories = service.categories();
        assertTrue(categories.contains("pdf"), "白名单里应该有 pdf");
        assertTrue(categories.contains("docx"));
        assertTrue(categories.contains("png"));
        assertTrue(categories.contains("zip"));
        assertTrue(categories.stream().noneMatch(s -> s.startsWith(".")), "扩展名不带点");
    }
}
