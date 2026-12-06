package com.smartqa.chat.support;

import com.smartqa.chat.model.agent.AgentConfig;
import com.smartqa.chat.model.vo.chat.AiChatReqVO;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link EffectiveChatParams} 的单元测试 —— 纯函数,不启 Spring 上下文、不连数据库、不烧 token。
 *
 * <p>⚠️ <b>这个类钉的是对话主链路的两条不变量</b>,改 {@code EffectiveChatParams.of()} 之前先看这里:
 * <ol>
 *   <li><b>agentId 为空 / 智能体查不到 → 行为与现在完全一致</b>({@link #noAgentIsIdenticalToRequestOnly()});</li>
 *   <li><b>智能体只填「请求没传」的那几项</b>,请求显式传了的一律不被覆盖。</li>
 * </ol>
 * 「人工跑一次觉得对」不够 —— 智能体一旦能覆盖请求参数,前端页面上用户手动选的值就会被悄悄改掉。
 */
class EffectiveChatParamsTests {

    // ────────────────────────── 不变量 1:没有智能体 = 行为不变 ──────────────────────────

    @Test
    @DisplayName("agent 为 null(没传 agentId / 查不到)→ 一个字段都不覆盖,与只用请求参数时逐字段相同")
    void noAgentIsIdenticalToRequestOnly() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");
        req.setModelName("deepseek");
        req.setTemperature(0.2);
        req.setNetworkSearch(true);
        req.setTools("datetime");

        EffectiveChatParams p = EffectiveChatParams.of(req, null);

        assertEquals("deepseek", p.modelName(), "模型名原样透传");
        assertNull(p.systemPrompt(), "系统提示词必须是 null —— 交给下游走全局默认身份,不能变成空串");
        assertEquals(0.2, p.temperature(), "温度原样透传");
        assertNull(p.maxCompletionTokens(), "没智能体就没有 maxTokens,不能凭空造一个");
        assertTrue(p.webSearch(), "联网搜索原样透传");
        assertEquals("datetime", p.tools(), "工具原样透传");
    }

    @Test
    @DisplayName("agent 为 null 且请求什么都没传 → 落到全局默认(温度 0.7 / 不联网 / 模型与工具交给下游)")
    void noAgentAndEmptyRequestFallsBackToDefaults() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");

        EffectiveChatParams p = EffectiveChatParams.of(req, null);

        assertNull(p.modelName());
        assertNull(p.systemPrompt());
        assertEquals(AiChatReqVO.DEFAULT_TEMPERATURE, p.temperature());
        assertNull(p.maxCompletionTokens());
        assertFalse(p.webSearch());
        assertNull(p.tools());
    }

    @Test
    @DisplayName("查不到的智能体(=空配置)也什么都不覆盖")
    void emptyAgentConfigOverridesNothing() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");
        req.setModelName("m3");

        EffectiveChatParams p = EffectiveChatParams.of(req, AgentConfig.empty());

        assertEquals("m3", p.modelName());
        assertNull(p.systemPrompt());
        assertEquals(AiChatReqVO.DEFAULT_TEMPERATURE, p.temperature());
        assertNull(p.maxCompletionTokens());
        assertFalse(p.webSearch());
        assertNull(p.tools());
    }

    // ────────────────────────── 不变量 2:智能体只填「没传」的那几项 ──────────────────────────

    @Test
    @DisplayName("请求什么都没传 → 智能体的 6 项配置全部生效")
    void agentFillsEverythingTheRequestOmitted() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");

        EffectiveChatParams p = EffectiveChatParams.of(req, fullAgent());

        assertEquals("agent-model", p.modelName());
        assertEquals("你是客服助手", p.systemPrompt());
        assertEquals(0.3, p.temperature());
        assertEquals(2048, p.maxCompletionTokens());
        assertTrue(p.webSearch());
        assertEquals("datetime,amap", p.tools());
    }

    @Test
    @DisplayName("请求显式传了的那几项不被智能体覆盖")
    void requestWinsOverAgent() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");
        req.setModelName("my-model");
        req.setTemperature(1.5);
        req.setNetworkSearch(false);
        req.setTools("none");

        EffectiveChatParams p = EffectiveChatParams.of(req, fullAgent());

        assertEquals("my-model", p.modelName(), "模型:请求优先");
        assertEquals(1.5, p.temperature(), "温度:请求优先");
        assertFalse(p.webSearch(), "联网搜索:请求显式传 false 就得是 false,不能被智能体的 true 顶掉");
        assertEquals("none", p.tools(), "工具:请求优先");
        // 请求没传的仍然由智能体补上
        assertEquals("你是客服助手", p.systemPrompt(), "系统提示词:请求没有这一项,智能体生效");
        assertEquals(2048, p.maxCompletionTokens(), "maxTokens:请求没有这一项,智能体生效");
    }

    @Test
    @DisplayName("请求传了「与默认值相同」的值也算显式传,不被智能体覆盖")
    void requestValueEqualToDefaultStillCountsAsExplicit() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");
        req.setTemperature(AiChatReqVO.DEFAULT_TEMPERATURE); // 0.7,和默认一样
        req.setNetworkSearch(false);

        EffectiveChatParams p = EffectiveChatParams.of(req, fullAgent());

        assertEquals(0.7, p.temperature(), "前端传了 0.7 就是 0.7,不能因为「和默认一样」被智能体的 0.3 顶掉");
        assertFalse(p.webSearch(), "前端传了 false 就是 false");
    }

    // ────────────────────────── 边界:空值怎么算 ──────────────────────────

    @Test
    @DisplayName("请求传空串 = 没选 → 用智能体的")
    void blankRequestValueFallsThroughToAgent() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");
        req.setModelName("");
        req.setTools("   ");

        EffectiveChatParams p = EffectiveChatParams.of(req, fullAgent());

        assertEquals("agent-model", p.modelName());
        assertEquals("datetime,amap", p.tools());
    }

    @Test
    @DisplayName("智能体把工具配成空列表 = 一个工具都不开(必须传 none,不能退化成「用默认工具」)")
    void agentWithEmptyToolListDisablesAllTools() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");

        AgentConfig agent = new AgentConfig(null, null, null, null, null, null,
                List.of(), null, null);

        assertEquals("none", EffectiveChatParams.of(req, agent).tools(),
                "空列表的语义是「明确全关」,null 才是「用 app.tools.default-tools」");
    }

    @Test
    @DisplayName("智能体没配工具(null)→ 不覆盖,交给 app.tools.default-tools")
    void agentWithoutToolsDoesNotOverride() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");

        AgentConfig agent = new AgentConfig(null, null, null, null, null, null,
                null, null, null);

        assertNull(EffectiveChatParams.of(req, agent).tools());
    }

    @Test
    @DisplayName("智能体的空串系统提示词 = 没配 → 不覆盖(不能把默认身份换成空)")
    void blankAgentSystemPromptIsIgnored() {
        AiChatReqVO req = new AiChatReqVO();
        req.setMessage("你好");

        AgentConfig agent = new AgentConfig("   ", null, null, null, null, null, null, null, null);

        assertNull(EffectiveChatParams.of(req, agent).systemPrompt());
    }

    // ────────────────────────── 测试数据 ──────────────────────────

    /** 6 项全配的智能体 —— 用它一眼看出「哪些字段真的生效」。 */
    private static AgentConfig fullAgent() {
        return new AgentConfig(
                "你是客服助手",
                "agent-model",
                0.3,
                2048,
                true,
                "medium",
                List.of("datetime", "amap"),
                true,
                List.of("kb-1"));
    }
}
