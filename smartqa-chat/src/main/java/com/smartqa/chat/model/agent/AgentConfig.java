package com.smartqa.chat.model.agent;

import java.util.List;

/**
 * 对话链路真正用到的智能体配置子集 —— 从 catalog 的 {@code AgentConfigVO} 里挑出来的。
 *
 * <p>⚠️ <b>为什么在 chat 模块里另立一份,而不是让 chat 依赖 catalog 的 VO</b>:
 * chat 的 pom 不依赖 catalog(Maven 依赖限制),两边只能通过 HTTP 契约来往。
 * 这份是<b>契约的读侧形状</b>,只保留对话链路真的会用的字段 ——
 * catalog 那边 {@code AgentConfigVO} 有四十多个字段,全搬过来会把「改一个字段」变成跨服务协商。
 *
 * <p>⚠️ <b>全字段可空</b>:null = 「智能体没配这一项」= <b>不覆盖</b>,由请求参数或全局默认接手。
 * 这和 catalog 那边「全指针语义」是一致的,别在这里给默认值。
 *
 * @param systemPrompt        系统提示词(null = 不覆盖,走全局默认身份)
 * @param modelId             对话模型 ID(null = 不覆盖,走请求的 modelName 或默认模型)
 * @param temperature         采样温度(null = 不覆盖)
 * @param maxCompletionTokens 单次回复最大 token(null = 不覆盖)
 * @param thinking            是否开启思考模式(null = 不覆盖)
 * @param reasoningEffort     推理强度(null = 不覆盖)
 * @param allowedTools        允许使用的工具短名(null = 不覆盖;空列表 = 一个工具都不开)
 * @param webSearchEnabled    是否开启联网搜索(null = 不覆盖)
 * @param knowledgeBases      绑定的知识库 ID(<b>当前未接入对话链路</b>,见 {@code EffectiveChatParams})
 */
public record AgentConfig(String systemPrompt,
                          String modelId,
                          Double temperature,
                          Integer maxCompletionTokens,
                          Boolean thinking,
                          String reasoningEffort,
                          List<String> allowedTools,
                          Boolean webSearchEnabled,
                          List<String> knowledgeBases) {

    /** 空配置 —— 智能体查不到 / 没配任何东西时用它,语义等价于「什么都不覆盖」。 */
    public static AgentConfig empty() {
        return new AgentConfig(null, null, null, null, null, null, null, null, null);
    }
}
