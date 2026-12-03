package com.smartqa.retrieval.controller;

import com.smartqa.common.api.ProjectionRequest;
import com.smartqa.common.api.RetrievalQuery;
import com.smartqa.common.api.RetrievalResponse;
import com.smartqa.retrieval.service.ProjectionService;
import com.smartqa.retrieval.service.RagService;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 检索服务的对外接口 —— <b>只给内部服务调</b>。
 *
 * <p>⚠️ 路径用 {@code /internal/} 前缀:这条链路是服务间的,不是给前端用的。
 * 前端看到的检索能力应该包在 chat 服务里(连同提示词拼装一起),
 * 不该让浏览器直接调「三路召回」这种内部结构。
 */
@RestController
@RequestMapping("/internal/retrieval")
@Slf4j
public class RetrievalController {

    /** 检索服务 */
    private final RagService ragService;

    /** 投影服务 —— 索引的唯一写者 */
    private final ProjectionService projectionService;

    public RetrievalController(RagService ragService, ProjectionService projectionService) {
        this.ragService = ragService;
        this.projectionService = projectionService;
    }

    /**
     * 检索知识库。
     *
     * @param query 检索条件
     * @return 命中的知识块(没命中是空列表)
     */
    @PostMapping("/search")
    public RetrievalResponse search(@RequestBody RetrievalQuery query) {
        List<com.smartqa.common.api.RagHitVO> hits = ragService.search(
                query.question(), query.kbId(),
                (query.topK() == null) ? 0 : query.topK());
        log.info("[retrieval-api] 检索「{}」命中 {} 条", query.question(), hits.size());
        return new RetrievalResponse(hits);
    }

    /**
     * 写投影 —— 向量表 + ES 索引 + 读模型。
     *
     * <p>⚠️ <b>这是索引的唯一写入口</b>:knowledge 服务切完块调这里,
     * 自己不碰向量表也不碰 ES —— 这样「双写不一致」不会横跨两个服务。
     *
     * @param request 投影内容
     */
    @PostMapping("/projection")
    public void upsertProjection(@RequestBody ProjectionRequest request) {
        projectionService.upsert(request);
    }

    /**
     * 删投影 —— 文件被删时把索引里的痕迹一起清掉。
     *
     * @param mdStorageId 知识库文件 ID
     */
    @DeleteMapping("/projection/{mdStorageId}")
    public void deleteProjection(@PathVariable Long mdStorageId) {
        projectionService.delete(mdStorageId);
    }
}
