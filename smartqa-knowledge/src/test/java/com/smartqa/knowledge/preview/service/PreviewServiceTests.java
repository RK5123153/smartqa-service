package com.smartqa.knowledge.preview.service;

import com.smartqa.common.MybatisTestSupport;
import com.smartqa.common.config.CustomerServiceProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.Response;
import com.smartqa.knowledge.domain.dos.AiCustomerServiceMdStorageDO;
import com.smartqa.knowledge.domain.mapper.AiCustomerServiceMdStorageMapper;
import com.smartqa.knowledge.model.vo.customer.FileContentVO;
import com.smartqa.knowledge.service.CustomerService;
import com.smartqa.knowledge.support.MarkdownFileStore;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 文件预览服务(PDF 字节流 + 预览元信息)的真库测试 —— <b>连的是真 PostgreSQL(pg_knowledge)</b>。
 *
 * <p>⚠️ <b>不起 Spring 上下文</b>:手工搭一个 {@link SqlSessionFactory} 连真库
 * (见 {@link MybatisTestSupport});{@link CustomerService} 用 Mockito 打桩
 * (它依赖 embedding / 向量化那一整套,不是这里要测的东西)。
 *
 * <p>⚠️ <b>必须显式传库地址</b>:
 * {@code -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/pg_knowledge}
 * —— 默认连的是 {@code robot} 库,里面没有知识库文件表。
 */
class PreviewServiceTests {

    private static SqlSessionFactory factory;
    /**
     * 本次用例插进去的行(用完删掉,不污染库里的存量数据)
     */
    private final java.util.List<Long> insertedIds = new java.util.ArrayList<>();
    @TempDir
    Path storageDir;
    private SqlSession session;
    private AiCustomerServiceMdStorageMapper mapper;
    private CustomerService customerService;
    private PreviewService service;

    @BeforeAll
    static void setUpFactory() throws Exception {
        factory = MybatisTestSupport.sessionFactory(AiCustomerServiceMdStorageMapper.class);
    }

    @BeforeEach
    void openSession() {
        session = factory.openSession();
        mapper = session.getMapper(AiCustomerServiceMdStorageMapper.class);
        customerService = mock(CustomerService.class);

        CustomerServiceProperties properties = new CustomerServiceProperties();
        properties.setMdStoragePath(storageDir.toString());
        service = new PreviewService(mapper, new MarkdownFileStore(properties), customerService);
    }

    @AfterEach
    void cleanUp() {
        try {
            // ⚠️ 测试库的会话是 autoCommit 的,rollback 没用 —— 插进去的行要自己删
            for (Long id : insertedIds) {
                mapper.deleteById(id);
            }
            session.commit();
        } finally {
            session.close();
            insertedIds.clear();
        }
    }

    @Test
    @DisplayName("PDF 预览 → 字节原样回来,文件名原样")
    void pdfReturnsBytes() throws Exception {
        byte[] content = "%PDF-1.7 fake pdf bytes".getBytes(StandardCharsets.UTF_8);
        String relativePath = "2026/04/" + UUID.randomUUID() + ".pdf";
        Path target = storageDir.resolve(relativePath);
        Files.createDirectories(target.getParent());
        Files.write(target, content);

        Long id = insertFile("it-preview-test.pdf", relativePath, target);

        PreviewService.PdfPayload payload = service.pdf(id);
        assertArrayEquals(content, payload.bytes(), "字节要原样回来");
        assertEquals("it-preview-test.pdf", payload.fileName());
    }

    @Test
    @DisplayName("不是 PDF → ARTIFACT_TYPE_NOT_SUPPORTED(20046)")
    void notPdfThrows() throws Exception {
        String relativePath = "2026/04/" + UUID.randomUUID() + ".md";
        Path target = storageDir.resolve(relativePath);
        Files.createDirectories(target.getParent());
        Files.writeString(target, "# hi", StandardCharsets.UTF_8);

        Long id = insertFile("it-preview-test.md", relativePath, target);

        BizException ex = assertThrows(BizException.class, () -> service.pdf(id));
        assertEquals(ResponseCodeEnum.ARTIFACT_TYPE_NOT_SUPPORTED.getErrorCode(), ex.getErrorCode());
    }

    @Test
    @DisplayName("文件不存在 → PREVIEW_NOT_FOUND(20048)")
    void missingFileThrows() {
        BizException ex = assertThrows(BizException.class, () -> service.pdf(999_999_999L));
        assertEquals(ResponseCodeEnum.PREVIEW_NOT_FOUND.getErrorCode(), ex.getErrorCode());
        assertEquals("20048", ex.getErrorCode());
    }

    @Test
    @DisplayName("预览元信息 → 结构就是前端已有的 FileContentResponse(id/originalFileName/fileType/content)")
    void previewReturnsFrontendShape() {
        Long id = insertFile("it-preview-test.pdf", "2026/04/x.pdf", storageDir.resolve("2026/04/x.pdf"));

        FileContentVO expected = FileContentVO.builder()
                .id(id)
                .originalFileName("it-preview-test.pdf")
                .fileType("pdf")
                .content(null)
                .build();
        when(customerService.fileContent(anyLong())).thenReturn(Response.success(expected));

        Response<FileContentVO> response = service.preview(id);
        assertNotNull(response.getData());
        assertEquals(id, response.getData().getId());
        assertEquals("it-preview-test.pdf", response.getData().getOriginalFileName());
        assertEquals("pdf", response.getData().getFileType());
        org.junit.jupiter.api.Assertions.assertNull(response.getData().getContent(),
                "PDF 的 content 必须是 null(前端靠它判断改走 /pdf 取字节)");
    }

    /**
     * 插一条知识库文件行 —— 只填必填列,其余走数据库默认值。
     *
     * @return 新行的 id
     */
    private Long insertFile(String originalFileName, String relativePath, Path realFile) {
        AiCustomerServiceMdStorageDO row = AiCustomerServiceMdStorageDO.builder()
                .originalFileName(originalFileName)
                .newFileName(originalFileName)
                .filePath(relativePath)
                .fileSize(10L)
                .status(0)
                .deleted(false)
                .build();
        mapper.insert(row);
        session.commit();
        insertedIds.add(row.getId());
        return row.getId();
    }
}
