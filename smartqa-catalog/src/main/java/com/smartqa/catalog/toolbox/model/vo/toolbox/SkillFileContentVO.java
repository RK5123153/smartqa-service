package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 技能包里的一个文件的内容。
 *
 * <p>文本文件给 {@code content}（UTF-8）；二进制文件给 base64 编码的 {@code content} 且 {@code binary=true}。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SkillFileContentVO {

    /**
     * 相对路径
     */
    private String path;

    /**
     * 字节数
     */
    private Long size;

    /**
     * 编码：utf-8 / base64
     */
    private String encoding;

    /**
     * 文件内容
     */
    private String content;

    /**
     * MIME 类型
     */
    private String mediaType;

    /**
     * 是否被截断（超过单文件上限）
     */
    private Boolean truncated;

    /**
     * 是否二进制
     */
    private Boolean binary;
}
