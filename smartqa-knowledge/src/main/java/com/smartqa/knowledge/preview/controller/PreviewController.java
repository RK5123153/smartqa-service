package com.smartqa.knowledge.preview.controller;

import com.smartqa.common.utils.Response;
import com.smartqa.knowledge.model.vo.customer.FileContentVO;
import com.smartqa.knowledge.preview.service.PreviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

/**
 * 文件预览控制器 —— {@code /customer-service/file/{id}/pdf}(契约 B-6)、
 * {@code /customer-service/file/{id}/preview}(契约 B-7)。
 *
 * <p>⚠️ <b>网关不用加 route</b>:{@code /customer-service/**} 已经整体指向 knowledge
 * (route {@code customer-service-knowledge})。
 *
 * <p>⚠️ <b>和既有的 {@code GET /customer-service/file/{id}/content} 不冲突</b>:
 * 路径段完全不同(这里是 {@code /pdf} 和 {@code /preview}),老接口的行为一个字都没改。
 * 老接口对 PDF 仍然返 {@code content=null};新增的 {@code /pdf} 才是真正能拿到字节的那条路。
 *
 * <p>⚠️ <b>B-7 的返回结构就是前端已有的 {@code FileContentResponse}</b>
 * ({@code id} / {@code originalFileName} / {@code fileType} / {@code content}),
 * 一个字段都不多不少 —— 前端 {@code src/types/api.d.ts:414-421} 已经有这个类型。
 */
@RestController
@RequestMapping("/customer-service/file")
@Tag(name = "文件预览", description = "/customer-service/file/{id}/pdf、/preview —— PDF 原始字节流与预览元信息")
public class PreviewController {

    private final PreviewService previewService;

    public PreviewController(PreviewService previewService) {
        this.previewService = previewService;
    }

    /**
     * PDF 原始字节流 —— 契约 B-6。
     *
     * <p>⚠️ <b>用 {@code inline} 而不是 {@code attachment}</b>:这是给前端渲染用的
     * (前端拿 blob 自己塞进 pdf.js / iframe),不是给浏览器直接下载的。
     */
    @GetMapping("/{id}/pdf")
    @Operation(summary = "PDF 预览字节流",
            description = "按文件 id 取 PDF 原始字节;前端自己渲染(pdf.js / iframe)")
    public ResponseEntity<byte[]> pdf(@PathVariable("id") Long id) {
        PreviewService.PdfPayload payload = previewService.pdf(id);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_PDF);
        headers.setContentLength(payload.bytes().length);
        headers.setContentDisposition(ContentDisposition.inline()
                .filename(payload.fileName() == null ? "preview.pdf" : payload.fileName(),
                        StandardCharsets.UTF_8)
                .build());
        return new ResponseEntity<>(payload.bytes(), headers, HttpStatus.OK);
    }

    /**
     * 预览元信息 —— 契约 B-7。
     *
     * <p>⚠️ <b>PDF 的 {@code content} 是 null</b>(二进制不当文本读)——
     * 前端看到 {@code fileType=pdf} 就改去 {@code /pdf} 取字节。
     */
    @GetMapping("/{id}/preview")
    @Operation(summary = "文件预览信息",
            description = "按文件 id 取预览信息(id/originalFileName/fileType/content);PDF 的 content 为 null")
    public Response<FileContentVO> preview(@PathVariable("id") Long id) {
        return previewService.preview(id);
    }
}
