package com.smartqa.chat.support;

import com.smartqa.chat.model.agent.AgentConfig;
import com.smartqa.chat.model.vo.chat.AiChatReqVO;
import java.util.List;

/**
 * 这一轮对话<b>真正生效</b>的参数 —— 请求参数与智能体配置合并后的结果。
 *
 * <p><b>合并规则只有一条</b>:<b>请求显式传了的优先,智能体只填没传的那几项。</b>
 * 前端在对话页选了智能体之后,页面上自己还留着模型 / 温度 / 工具的选择,
 * 用户手动改过的值不该被智能体悄悄盖掉。
 *
 * <p>⚠️ <b>agentId 为空时本类退化成「原样返回请求参数」</b> ——
 * 这是「建了智能体不改变任何对话」这条不变量的落点,由
 * {@code EffectiveChatParamsTests} 钉住,别在这里加任何「顺便优化」。
 *
 * <p>⚠️ <b>{@code knowledgeBases} 目前不接入</b>:对话主链路没有 RAG advisor
 * (客服那条 {@code CustomerServiceAdvisor} 是另一条链路),接进来等于在主链路上新增一次
 * 跨服务检索调用。智能体的知识库语义留给后续单独评估,不在这次改动里做。
 *
 * @param modelName           生效的模型标识(null = 走默认 provider 的默认模型)
 * @param systemPrompt        生效的系统提示词(null = 走全局默认身份)
 * @param temperature         生效的温度(总是有值,缺省 {@link AiChatReqVO#DEFAULT_TEMPERATURE})
 * @param maxCompletionTokens 生效的最大 token(null = 不限制,沿用模型默认)
 * @param webSearch           生效的联网搜索开关(总是有值,缺省 false)
 * @param tools               生效的工具短名串(null = 走 {@code app.tools.default-tools})
 */
public record EffectiveChatParams(String modelName,
                                  String systemPrompt,
                                  double temperature,
                                  Integer maxCompletionTokens,
                                  boolean webSearch,
                                  String tools) {

    /**
     * 合并请求参数与智能体配置。
     *
     * @param req   请求入参(不会为 null)
     * @param agent 智能体配置;{@code null} 表示没传 agentId 或查不到,此时<b>只</b>用请求参数
     */
    public static EffectiveChatParams of(AiChatReqVO req, AgentConfig agent) {
        // 没智能体 → 一个字段都不覆盖,行为与「没有智能体这个概念」时逐字节一致。
        if (agent == null) {
            return new EffectiveChatParams(
                    req.getModelName(),
                    null,
                    req.temperatureOrDefault(),
                    null,
                    req.networkSearchEnabled(),
                    req.getTools());
        }
        return new EffectiveChatParams(
                firstNonBlank(req.getModelName(), agent.modelId()),
                blankToNull(agent.systemPrompt()),
                // 温度 / 联网搜索要区分「没传」和「传了 false/0.7」,所以看原始字段而不是读法。
                req.getTemperature() != null ? req.getTemperature() : orDefault(agent.temperature(), req.temperatureOrDefault()),
                agent.maxCompletionTokens(),
                req.getNetworkSearch() != null ? req.networkSearchEnabled() : Boolean.TRUE.equals(agent.webSearchEnabled()),
                firstNonBlank(req.getTools(), joinTools(agent.allowedTools())));
    }

    /** 请求值优先;请求是空串(前端没选)时用智能体的;两个都空返回 null(交给下游走默认)。 */
    private static String firstNonBlank(String fromRequest, String fromAgent) {
        if (fromRequest != null && !fromRequest.isBlank()) {
            return fromRequest;
        }
        return blankToNull(fromAgent);
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s;
    }

    private static double orDefault(Double fromAgent, double fallback) {
        return fromAgent != null ? fromAgent : fallback;
    }

    /**
     * 工具短名列表 → {@code ?tools=} 那种逗号串。
     *
     * <p>⚠️ <b>空列表不能返回 null</b>:null 的语义是「用配置的默认工具」,
     * 而智能体明确配了「一个工具都不开」时要传 {@code none}。
     */
    private static String joinTools(List<String> allowedTools) {
        if (allowedTools == null) {
            return null;
        }
        return allowedTools.isEmpty() ? "none" : String.join(",", allowedTools);
    }
}
