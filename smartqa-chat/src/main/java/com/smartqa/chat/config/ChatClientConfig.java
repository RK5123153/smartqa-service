package com.smartqa.chat.config;

import com.smartqa.chat.advisor.MyLoggerAdvisor;
import com.smartqa.chat.advisor.StreamAnswerAdvisor;
import com.smartqa.chat.advisor.TokenUsageAdvisor;
import com.smartqa.common.config.ChatModelRegistry;
import com.smartqa.common.support.PromptComposer;
import com.smartqa.common.config.ModelCatalogProperties.ProviderConfig;
import com.smartqa.common.config.ModelCatalogProperties;
import java.util.List;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.context.annotation.Bean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;

/**
 * ChatClient 客户端配置 —— 绑定到 {@code app.default-provider} 的 default-model。
 *
 * <p>⚠️ 不挂 MessageChatMemoryAdvisor:它的 {@code after()} 会把所有 Generation(含思考)写进记忆,
 * 导致后续轮次跟着英文推理流说话;记忆改由 {@code ChatClientController} 显式管理(只回写正文)。
 */
/**
 * ⚠️ <b>只在「本服务真的要调聊天模型」时才建</b>:它依赖 {@code ChatModelRouter},
 * 而路由依赖模型清单(在 catalog 服务手里)。
 * 关掉的方式:本服务的 application.yml 里设 {@code app.models.enabled: false}。
 */
@ConditionalOnProperty(prefix = "app.chat-model", name = "enabled",
        havingValue = "true", matchIfMissing = true)
@Configuration
public class ChatClientConfig {





    /**
     * 拼一条 system prompt:调用方临时指定的角色 + 输出格式规则。
     *
     * <p>不传角色 → 用 {@link #DEFAULT_SYSTEM};传了 → 换掉身份、保留格式规则
     * (那几条是跟前端渲染器对着写的,换角色不等于放弃排版约定)。
     */
    public static String composeSystem(String customRole) {
        return PromptComposer.composeSystem(customRole);
    }

    /**
     * 唯一 ChatClient bean:从 ChatModelRegistry 取默认 provider 的 default-model。
     */
    @Bean
    public ChatClient chatClient(ChatModelRegistry registry, ModelCatalogProperties catalog) {
        String dp = catalog.getDefaultProvider();
        // ⚠️ 必须判空:default-provider 没配 / 配错名字 → 启动期 NPE,报错完全看不出是「配置漏了」。
        if (dp == null || dp.isBlank()) {
            throw new IllegalStateException("app.default-provider 没配,无法确定默认模型");
        }
        ProviderConfig cfg = catalog.getModels().get(dp);
        if (cfg == null) {
            throw new IllegalStateException(
                    "app.default-provider='" + dp + "' 在 app.models 里找不到对应配置");
        }
        if (cfg.getDefaultModel() == null || cfg.getDefaultModel().isBlank()) {
            throw new IllegalStateException(
                    "app.models." + dp + ".default-model 没配,无法确定默认模型");
        }
        ChatModel chatModel = registry.getOrBuild(dp, cfg.getDefaultModel());

        return ChatClient.builder(chatModel)
                // defaultSystem:调用方没显式设 system 时用这条(与 ChatController 共用同一常量)
                .defaultSystem(PromptComposer.DEFAULT_SYSTEM)
                .defaultAdvisors(defaultAdvisors())
                .build();
    }

    /**
     * 所有 ChatClient 实例共用的 advisor 链。
     *
     * <p>⚠️ 抽成方法只有一个原因:动态选模型的路径({@code /v1/chat/completions})要自己建 ChatClient,
     * 两处各写一份 advisor 列表,改一处忘了另一处,日志和 token 统计就会时有时无。
     *
     * <p>四个 advisor 都是无状态的,多个 ChatClient 共用同一批实例没问题。
     */
    public static List<Advisor> defaultAdvisors() {
        // SimpleLoggerAdvisor(DEBUG 全量出入参)、MyLoggerAdvisor(INFO 进出节点标记)、TokenUsageAdvisor(INFO token usage)、StreamAnswerAdvisor(INFO 完整回答)
        return List.of(new SimpleLoggerAdvisor(), new MyLoggerAdvisor(),
                new TokenUsageAdvisor(), new StreamAnswerAdvisor());
    }
}
