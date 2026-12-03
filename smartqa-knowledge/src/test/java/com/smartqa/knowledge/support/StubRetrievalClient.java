package com.smartqa.knowledge.support;

import com.smartqa.common.api.ProjectionRequest;
import com.smartqa.common.api.RetrievalQuery;
import com.smartqa.common.api.RetrievalResponse;
import com.smartqa.common.client.RetrievalClient;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 假的检索客户端 —— 记录 knowledge 服务往检索侧交了几次投影。
 *
 * <p>⚠️ <b>为什么 knowledge 的测试不再直接连向量库</b>:拆成服务之后,
 * 向量表和 ES 索引归 retrieval 服务独占,knowledge 只负责「切块 + 交出去」。
 * 所以这里断言的是<b>「调了投影 API」</b>,而不是「向量表里真的多了一行」——
 * 后者那是 retrieval 服务的测试范围。
 */
public class StubRetrievalClient implements RetrievalClient {

    /** 写过投影的文件 ID(按顺序) */
    private final List<Long> upserted = new CopyOnWriteArrayList<>();

    /** 删过投影的文件 ID(按顺序) */
    private final List<Long> deleted = new CopyOnWriteArrayList<>();

    /** 最近一次写投影的完整请求 */
    private volatile ProjectionRequest lastRequest;

    /** 检索要返回什么 */
    private volatile RetrievalResponse searchResult = RetrievalResponse.empty();

    @Override
    public RetrievalResponse search(RetrievalQuery query) {
        return searchResult;
    }

    @Override
    public void upsertProjection(ProjectionRequest request) {
        if (request == null) {
            return;
        }
        upserted.add(request.mdStorageId());
        lastRequest = request;
    }

    /**
     * 记一笔「这个文件的投影已经写过了」—— 用例里模拟「向量化已完成」的前置状态。
     *
     * <p>⚠️ 为什么不走 {@link #upsertProjection}:那会把 lastRequest 也覆盖掉,
     * 而有些用例要断言的是「本轮交出去的块」,不能被前置状态污染。
     */
    public void markProjected(Long mdStorageId) {
        upserted.add(mdStorageId);
    }

    @Override
    public void deleteProjection(Long mdStorageId) {
        deleted.add(mdStorageId);
    }

    /** 写过投影的文件 ID */
    public List<Long> upserted() {
        return new ArrayList<>(upserted);
    }

    /** 删过投影的文件 ID */
    public List<Long> deleted() {
        return new ArrayList<>(deleted);
    }

    /** 最近一次写投影的请求 */
    public ProjectionRequest lastRequest() {
        return lastRequest;
    }

    /** 设置检索的返回值 */
    public void searchResult(RetrievalResponse response) {
        this.searchResult = response;
    }
}
