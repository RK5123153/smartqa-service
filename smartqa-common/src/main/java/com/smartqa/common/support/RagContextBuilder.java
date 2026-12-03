package com.smartqa.common.support;

import com.smartqa.common.api.RagHitVO;
import java.util.List;

/**
 * 把命中的知识块拼成「喂给模型的那段上下文」。
 *
 * <p>⚠️ <b>为什么放在 common 而不是 retrieval</b>:拼上下文是<b>提示词拼装</b>的一部分,
 * 属于 chat 的活;检索服务只负责「找到什么」,不负责「怎么喂给模型」。
 * 两边都要用到它(chat 拼、retrieval 自测),所以放契约层。
 */
public final class RagContextBuilder {

    private RagContextBuilder() {
    }

    /**
     * 命中列表 → 上下文文本。
     *
     * @param hits 命中的知识块
     * @return 拼好的上下文(没命中是空串)
     */
    public static String buildContext(List<RagHitVO> hits) {
        if (hits == null || hits.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("以下是知识库中的相关内容,请<b>优先依据这些内容回答</b>,")
                .append("内容里没有的不要瞎编:\n\n");
        int index = 1;
        for (RagHitVO hit : hits) {
            sb.append('[').append(index++).append("] 来源：")
                    .append(hit.getOriginalFileName() == null ? "知识库" : hit.getOriginalFileName())
                    .append('\n').append(hit.getContent()).append("\n\n");
        }
        return sb.toString();
    }
}
