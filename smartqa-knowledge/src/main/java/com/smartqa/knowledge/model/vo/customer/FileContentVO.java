package com.smartqa.knowledge.model.vo.customer;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 文件内容预览的响应 —— {@code GET /customer-service/file/{id}/content}。
 *
 * <p>⚠️ <b>{@code content} 可能为 null,前端要能兜住</b>:
 * <ul>
 *   <li>PDF 是二进制,不当文本读 —— {@code fileType=pdf}、{@code content=null},
 *       前端自己决定怎么处理(下载 / 交给浏览器插件 / 显示「暂不支持在线预览」);</li>
 *   <li>Word 走 Tika 抽出纯文本;抽失败(文件坏了)时 {@code content} 也是 null。</li>
 * </ul>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FileContentVO {

    /**
     * 文件 ID(知识库文件表的主键)
     */
    private Long id;

    /**
     * 原始文件名(展示用)
     */
    private String originalFileName;

    /**
     * 预览类型:{@code markdown} / {@code pdf} / {@code text}。
     *
     * <p>前端按它决定怎么渲染:{@code markdown} 走 Markdown 渲染器,
     * {@code pdf} 显示「无法在线预览」,{@code text} 按纯文本展示。
     */
    private String fileType;

    /**
     * 文件内容(文本);PDF 恒为 null —— 见类注释
     */
    private String content;
}
