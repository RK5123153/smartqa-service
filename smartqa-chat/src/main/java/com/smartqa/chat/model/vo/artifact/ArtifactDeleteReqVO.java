package com.smartqa.chat.model.vo.artifact;

import lombok.Data;

/**
 * 产物删除入参 —— {@code POST /v13/artifact/delete}(契约 B-2)。
 *
 * <p>⚠️ <b>两种寻址方式,至少给一组</b>:
 * <ul>
 *   <li><b>新方式(推荐):传 {@code id}</b> —— 产物有独立主键,按它删最准;</li>
 *   <li><b>旧方式(兼容)</b>:{@code sessionId} + {@code messageId} + {@code index} 三元组齐全时,
 *       按来源三元组删。</li>
 * </ul>
 *
 * <p>⚠️ <b>删的是「一份源文件的全部历史版本」</b>:一行 = 一份源文件,
 * 它的 N 次产出记在 {@code version_count} 里,删这一行那些版本一起没了。
 */
@Data
public class ArtifactDeleteReqVO {

    /**
     * 产物独立主键(和下面的三元组二选一)
     */
    private Long id;

    /**
     * 来源会话 ID(不透明字符串)
     */
    private String sessionId;

    /**
     * 来源消息 ID(不透明字符串)
     */
    private String messageId;

    /**
     * 来源消息内的序号(和 sessionId + messageId 一起用)
     */
    private Integer index;
}
