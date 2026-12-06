package com.smartqa.knowledge.preview.service;

import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.Response;
import com.smartqa.knowledge.domain.dos.AiCustomerServiceMdStorageDO;
import com.smartqa.knowledge.domain.mapper.AiCustomerServiceMdStorageMapper;
import com.smartqa.knowledge.model.vo.customer.FileContentVO;
import com.smartqa.knowledge.service.CustomerService;
import com.smartqa.knowledge.support.KnowledgeFileType;
import com.smartqa.knowledge.support.MarkdownFileStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 文件预览服务 —— PDF 原始字节流(契约 B-6)+ 预览元信息(契约 B-7)。
 *
 * <p>⚠️ <b>为什么落在这个模块</b>:PDF 的源文件和元数据都在 {@code pg_knowledge}
 * (表 {@code t_ai_customer_service_md_storage}),让产物那边(chat)跨服务传字节既不划算也不合规
 * (ArchUnit 规则 1:chat 不能 import knowledge)。所以预览段整体落在 knowledge 这边,
 * 网关 {@code /customer-service/**} 已经指向 knowledge,<b>不需要新增 route</b>。
 *
 * <p>⚠️ <b>这一档只做「原始字节流 + 基础元信息」</b>:WeKnora 自己也没有服务端 PDF 渲染
 * ({@code GET /api/v1/knowledge/:id/preview} 只回原始字节流),结构化解析在 Python 的
 * {@code docreader/} 里。前端拿字节流自己用 pdf.js 渲染 —— 不引入重量级 PDF 解析依赖。
 *
 * <p>⚠️ <b>knowledge 不依赖 media</b>(ArchUnit 规则 3):这里只用本模块已有的
 * {@link MarkdownFileStore} 读字节,不跨模块调 media。
 */
@Service
@Slf4j
public class PreviewService {

    private final AiCustomerServiceMdStorageMapper mapper;

    private final MarkdownFileStore fileStore;

    private final CustomerService customerService;

    public PreviewService(AiCustomerServiceMdStorageMapper mapper,
                          MarkdownFileStore fileStore,
                          CustomerService customerService) {
        this.mapper = mapper;
        this.fileStore = fileStore;
        this.customerService = customerService;
    }

    /**
     * 取 PDF 的原始字节 —— 契约 B-6。
     *
     * @param id 知识库文件 ID
     * @return 字节 + 原始文件名
     * @throws BizException 文件不存在(20048)/ 不是 PDF(20046)/ 读失败(20049)
     */
    public PdfPayload pdf(Long id) {
        AiCustomerServiceMdStorageDO row = requireAliveFile(id);

        String fileName = (row.getOriginalFileName() != null)
                ? row.getOriginalFileName()
                : row.getNewFileName();
        if (KnowledgeFileType.of(fileName) != KnowledgeFileType.PDF) {
            // ⚠️ 不是 PDF:这个端点只服务 PDF,别的格式请走 /preview
            throw new BizException(ResponseCodeEnum.ARTIFACT_TYPE_NOT_SUPPORTED);
        }

        Path path = resolveFile(row);
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(path);
        } catch (IOException | RuntimeException e) {
            log.warn("[preview] 读 PDF 字节失败 id={}, path={}: {}", id, path, e.getMessage());
            throw new BizException(ResponseCodeEnum.PREVIEW_FAILED);
        }
        return new PdfPayload(bytes, fileName);
    }

    /**
     * 取预览元信息 —— 契约 B-7。
     *
     * <p>⚠️ <b>返回结构就是前端已有的 {@code FileContentResponse}</b>
     * ({@code id} / {@code originalFileName} / {@code fileType} / {@code content}),一个字段都不多:
     * 前端 {@code src/types/api.d.ts:414-421} 已经有这个类型,直接复用。
     *
     * <p>⚠️ <b>PDF 的 {@code content} 是 null</b>(二进制不当文本读)——
     * 前端看到 {@code fileType=pdf} 就改去 {@code GET /customer-service/file/{id}/pdf} 取字节。
     *
     * @param id 知识库文件 ID
     */
    public Response<FileContentVO> preview(Long id) {
        // ⚠️ 先自己判一次「在不在」:不然走 CustomerService 那条路,文件不存在时抛的是
        //    MD_FILE_NOT_FOUND(20009),和本接口约定的 PREVIEW_NOT_FOUND(20048) 对不上
        requireAliveFile(id);
        // ⚠️ 复用既有 /content 的读取逻辑(同一个模块内的服务调用,不违反 ArchUnit):
        //    markdown / pdf / text 三种预览类型、Tika 抽 Word、GBK 兜底都在那边,
        //    在这里重写一遍只会多一份漂移
        return customerService.fileContent(id);
    }

    /**
     * 按 ID 取一条<b>未删除</b>的知识库文件。
     *
     * <p>⚠️ <b>软删过的行也要挡</b>:MyBatis Plus 的 {@code selectById} 不认 {@code deleted} 标记。
     */
    private AiCustomerServiceMdStorageDO requireAliveFile(Long id) {
        if (id == null) {
            throw new BizException(ResponseCodeEnum.PREVIEW_NOT_FOUND);
        }
        AiCustomerServiceMdStorageDO row = mapper.selectById(id);
        if (row == null || Boolean.TRUE.equals(row.getDeleted())) {
            throw new BizException(ResponseCodeEnum.PREVIEW_NOT_FOUND);
        }
        return row;
    }

    /**
     * 库里记的落盘路径 → 绝对路径,并确认文件真的在。
     *
     * <p>⚠️ <b>路径只从数据库取</b>,不接受用户传;{@code MarkdownFileStore#resolve} 里有
     * normalize + startsWith(根目录) 的穿越校验。
     */
    private Path resolveFile(AiCustomerServiceMdStorageDO row) {
        String filePath = row.getFilePath();
        if (filePath == null || filePath.isBlank()) {
            // 老数据 / 手工插的行可能没有落盘路径 —— 按「找不到」处理
            throw new BizException(ResponseCodeEnum.PREVIEW_NOT_FOUND);
        }
        Path path;
        try {
            path = fileStore.resolve(filePath);
        } catch (IllegalArgumentException e) {
            // ⚠️ 非法路径(跳出存储根目录)按「找不到」处理,别把 500 抛给用户
            log.warn("[preview] 非法文件路径 id={}, path={}", row.getId(), filePath);
            throw new BizException(ResponseCodeEnum.PREVIEW_NOT_FOUND);
        }
        if (!Files.isRegularFile(path)) {
            throw new BizException(ResponseCodeEnum.PREVIEW_NOT_FOUND);
        }
        return path;
    }

    /**
     * PDF 字节的载荷。
     *
     * @param bytes    文件字节
     * @param fileName 原始文件名(写进 {@code Content-Disposition})
     */
    public record PdfPayload(byte[] bytes, String fileName) {
    }
}
