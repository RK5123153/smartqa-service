package com.smartqa.common.api;

import java.util.List;
import java.util.Map;

/**
 * 投影写入请求 —— <b>跨服务契约</b>。
 *
 * <p>knowledge 服务把切好的块交给 retrieval 服务,由它写进向量表 + ES 索引 + 读模型。
 *
 * <p>⚠️ <b>为什么索引只能由 retrieval 写</b>:向量表和 ES 索引是<b>检索侧的投影</b>,
 * 让两个服务都写就会出现「A 写了向量、B 写了 ES、两边不一致」这种谁也说不清的状态。
 * 把写入口收敛成一个,一致性问题就变成「一个服务内部的一个事务」。
 *
 * @param mdStorageId   知识库文件 ID
 * @param kbId          所属知识库 ID
 * @param fileName      原始文件名(展示来源用)
 * @param embeddingModel 用的 embedding 模型
 * @param chunks        切好的块
 */
public record ProjectionRequest(Long mdStorageId, Long kbId, String fileName,
                                String embeddingModel, List<ChunkPayload> chunks) {

    /**
     * 一个文档块。
     *
     * @param index    块序号(决定确定性 ID,也是 upsert 覆盖的依据)
     * @param text     块正文
     * @param metadata 附加元数据(文件 ID、标题、token 数……)
     */
    public record ChunkPayload(int index, String text, Map<String, Object> metadata) {
    }
}
