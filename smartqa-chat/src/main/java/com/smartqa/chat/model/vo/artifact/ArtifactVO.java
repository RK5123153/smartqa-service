package com.smartqa.chat.model.vo.artifact;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 产物(列表项 / 详情共用)—— 契约 §5.2 定死的字段。
 *
 * <p>⚠️ <b>这是「B 类」字段名</b>(前端 {@code src/types/} 下原本一个类型都没有),
 * 契约把名字定死了,前端会照抄 —— <b>改字段名 = 两边对不上</b>。
 *
 * <p>⚠️ <b>列表里不返存储 URL</b>:字节必须走单独的下载端点({@code GET /v13/artifact/download}),
 * 下载时服务端<b>重新校验归属</b>(WeKnora 的做法:无权访问和「不存在」统一返 404,不泄漏存在性)。
 * 这里返的是 {@code sourcePath}(相对存储根目录的路径),它只是元信息,不是可直接访问的地址。
 *
 * <p>⚠️ <b>{@code index} 字段名不变</b>:数据库列叫 {@code artifact_idx}、DO 字段叫
 * {@code artifactIdx},但对外协议里一直叫 {@code index}(前端按这个写)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ArtifactVO {

    /**
     * 产物独立主键 —— 删除/下载都按它来
     */
    private Long id;

    /**
     * 来源会话 ID(可空)—— 行尾「跳回会话」链接要用
     */
    private String sessionId;

    /**
     * 来源会话标题(快照,可空)
     */
    private String sessionTitle;

    /**
     * 来源消息 ID(可空)
     */
    private String messageId;

    /**
     * 来源消息内的序号(可空)
     */
    private Integer index;

    /**
     * 句柄:{@code resource://<handle>}(可空)
     */
    private String handle;

    /**
     * 文件名
     */
    private String fileName;

    /**
     * 扩展名(小写、不带点):pdf / docx / png …
     */
    private String fileType;

    /**
     * 文件字节数
     */
    private Long fileSize;

    /**
     * 存储相对路径(元信息,不是可直接访问的 URL)
     */
    private String sourcePath;

    /**
     * 创建时间(ISO-8601 文本)
     */
    private Instant createTime;

    /**
     * 版本徽章(&gt;1 才显示)
     */
    private Integer versionCount;
}
