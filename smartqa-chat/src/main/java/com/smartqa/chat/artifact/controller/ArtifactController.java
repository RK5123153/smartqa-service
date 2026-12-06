package com.smartqa.chat.artifact.controller;

import com.smartqa.chat.artifact.service.ArtifactService;
import com.smartqa.chat.model.vo.artifact.*;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 产物库控制器 —— {@code /v13/artifact/**}(契约 B-1 … B-5)。
 *
 * <p>⚠️ <b>网关前缀 {@code /v13/artifact/**} → {@code lb://smartqa-chat}</b>
 * (route id {@code artifact-library},架构师已加好)。前端两种形态都发:
 * 带 {@code /api} 前缀和不带 —— 网关的 RewritePath 会把 {@code /api} 剥掉。
 *
 * <p>⚠️ <b>下载(B-3)返的是二进制,不是信封</b>:列表/详情走 {@code Response} 信封,
 * 下载走 {@code Content-Disposition: attachment} 的字节流(前端用 blob 收)。
 */
@RestController
@RequestMapping("/v13/artifact")
@Tag(name = "产物库", description = "/v13/artifact/** —— 产物(会话/任务产出)的列表、下载、预览、删除")
public class ArtifactController {

    private final ArtifactService artifactService;

    public ArtifactController(ArtifactService artifactService) {
        this.artifactService = artifactService;
    }

    /**
     * 产物列表(分页)—— 契约 B-1。
     *
     * <p>⚠️ <b>列表不返存储 URL</b>:只返元数据。字节走 {@code GET /v13/artifact/download}。
     */
    @PostMapping("/list")
    @Operation(summary = "产物列表",
            description = "按关键字 + 扩展名白名单分页列产物;只返元数据,字节走下载端点")
    @ApiOperationLog(description = "产物列表")
    public PageResponse<ArtifactVO> list(@RequestBody @Valid ArtifactListReqVO req) {
        return artifactService.list(req);
    }

    /**
     * 删一个产物 —— 契约 B-2。
     *
     * <p>⚠️ <b>是墓碑软删</b>:行留着(标记 deleted + 记 deleted_time),字节回收留给 GC。
     * 按 {@code id} 删(兼容旧的三元组调用)。
     */
    @PostMapping("/delete")
    @Operation(summary = "删除产物", description = "按 id 删(兼容来源三元组);墓碑软删,删的是这份源文件的全部版本")
    @ApiOperationLog(description = "删除产物")
    public Response<ArtifactDeleteResultVO> delete(@RequestBody @Valid ArtifactDeleteReqVO req) {
        return Response.success(artifactService.delete(req));
    }

    /**
     * 下载产物字节 —— 契约 B-3。
     *
     * <p>⚠️ <b>返二进制,不走信封</b>:前端用 blob 收,再自己起一个 objectURL。
     */
    @GetMapping("/download")
    @Operation(summary = "下载产物",
            description = "按 id(或来源三元组)下载产物字节;Content-Disposition: attachment")
    public ResponseEntity<byte[]> download(@RequestParam(value = "id", required = false) Long id,
                                           @RequestParam(value = "sessionId", required = false) String sessionId,
                                           @RequestParam(value = "messageId", required = false) String messageId,
                                           @RequestParam(value = "index", required = false) Integer index) {
        ArtifactService.ArtifactDownload payload = artifactService.download(id, sessionId, messageId, index);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_OCTET_STREAM);
        headers.setContentLength(payload.size());
        // ⚠️ 文件名带中文时必须用 RFC 5987 的 filename*= 形式,不然浏览器收到的名字是乱码
        headers.setContentDisposition(ContentDisposition.attachment()
                .filename(payload.fileName() == null ? "artifact" : payload.fileName(),
                        StandardCharsets.UTF_8)
                .build());
        return new ResponseEntity<>(payload.content(), headers, org.springframework.http.HttpStatus.OK);
    }

    /**
     * 产物文本内容(预览用)—— 契约 B-4。
     *
     * <p>⚠️ <b>PDF 的 {@code content} 是 null</b>,不是报错 —— 前端改走下载端点自己渲染。
     */
    @GetMapping("/content")
    @Operation(summary = "产物内容预览",
            description = "按 id(或来源三元组)取产物的文本内容;PDF 的 content 为 null")
    public Response<ArtifactContentVO> content(@RequestParam(value = "id", required = false) Long id,
                                               @RequestParam(value = "sessionId", required = false) String sessionId,
                                               @RequestParam(value = "messageId", required = false) String messageId,
                                               @RequestParam(value = "index", required = false) Integer index) {
        return Response.success(artifactService.content(id, sessionId, messageId, index));
    }

    /**
     * 分类扩展名白名单 —— 契约 B-5。
     *
     * <p>⚠️ <b>返的是扩展名(不是类别名)</b>:前端按分类 tab 把对应的扩展名数组传给
     * {@code POST /v13/artifact/list} 的 {@code fileTypes}。
     */
    @GetMapping("/categories")
    @Operation(summary = "产物分类扩展名", description = "返白名单里的全部扩展名(小写、不带点),供前端按分类过滤")
    public Response<List<String>> categories() {
        return Response.success(artifactService.categories());
    }
}
