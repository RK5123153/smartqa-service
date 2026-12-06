package com.smartqa.chat.model.vo.artifact;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 产物内容预览 —— {@code GET /v1/artifacts/content}(契约 B-4)。
 *
 * <p>⚠️ <b>{@code content} 对 PDF 是 {@code null}</b>:PDF 是二进制,不当文本读
 * (和前端已有的 {@code FileContentResponse} 一个口径)。前端拿到 {@code fileType=pdf}
 * 就改走下载端点 {@code GET /v1/artifacts/download}。
 *
 * <p>⚠️ <b>{@code fileType} 用的是「预览类型」那套词({@code markdown} / {@code pdf} / {@code text})</b>,
 * 和前端 {@code DocumentPreview} 组件已有的判断一致;而列表项 {@code ArtifactVO.fileType}
 * 是<b>扩展名</b>(pdf / docx / png)。两个字段名一样、含义不同,各自在自己的文档里写清楚了。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArtifactContentVO {

    /**
     * 文件名
     */
    private String fileName;

    /**
     * 预览类型:markdown / pdf / text
     */
    private String fileType;

    /**
     * 文本内容;PDF 恒为 null
     */
    private String content;
}
