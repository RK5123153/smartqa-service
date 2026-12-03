package com.smartqa.common.client;

import com.smartqa.common.api.ProjectionRequest;
import com.smartqa.common.api.RetrievalQuery;
import com.smartqa.common.api.RetrievalResponse;

/**
 * 检索能力 —— <b>跨服务契约</b>。
 *
 * <p>chat 服务要「查知识库」,retrieval 服务拥有检索侧的一切(向量表 / ES 索引 / 嵌入模型 /
 * Rerank)。两边不直接依赖对方的实现包,只认这个接口。
 *
 * <p>⚠️ <b>检索必须同步</b>:它是「提问 → 回答」这条关键路径上的第一步,
 * 扔进 MQ 会让首 token 延迟变成「MQ 往返 + 轮询间隔」,比同步调用慢得多。
 * MQ 只用在「不着急」的地方(知识入库这类后台活)。
 */
public interface RetrievalClient {

    /**
     * 检索知识库。
     *
     * @param query 检索条件
     * @return 命中的知识块(没命中是空列表;服务异常抛异常,由调用方决定降级策略)
     */
    RetrievalResponse search(RetrievalQuery query);

    /**
     * 写投影 —— 把切好的块写进向量表 + ES 索引 + 读模型。
     *
     * <p>⚠️ <b>这是「检索侧索引的唯一写入口」</b>:knowledge 服务切完块就调它,
     * 自己不碰向量表也不碰 ES。这样「双写不一致」就从一个跨服务的难题,
     * 变成了 retrieval 服务内部的一个事务。
     *
     * <p>幂等:同一个 {@code mdStorageId} 写两次,结果是覆盖而不是叠加
     * (块的 ID 是确定性算出来的,向量表按主键 upsert)。
     *
     * @param request 投影内容
     */
    void upsertProjection(ProjectionRequest request);

    /**
     * 删投影 —— 文件被删时,把它的向量、ES 文档、读模型记录一起清掉。
     *
     * @param mdStorageId 知识库文件 ID
     */
    void deleteProjection(Long mdStorageId);
}
