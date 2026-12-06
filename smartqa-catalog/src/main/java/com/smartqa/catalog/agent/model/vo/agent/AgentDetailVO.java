package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * 智能体详情 —— = {@link AgentVO} 的全部字段 + {@code config}。
 *
 * <p>⚠️ <b>为什么不用继承</b>:出参 VO 的约定是
 * {@code @Data @AllArgsConstructor @NoArgsConstructor @Builder} 四个注解齐全,
 * 而 Lombok 的 {@code @Builder} 只收集<b>本类</b>的字段 —— 继承过来就得换
 * {@code @SuperBuilder},和项目里其它 VO 的写法就不一致了。
 * 这里把展示字段原样摊平,形状仍然是「AgentVO + config」,前端不用多解一层。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentDetailVO {

    /**
     * 主键
     */
    private Long id;

    /**
     * 机器可读标识
     */
    private String code;

    /**
     * 展示名
     */
    private String name;

    /**
     * 说明
     */
    private String description;

    /**
     * 头像(emoji / 图标名)
     */
    private String avatar;

    /**
     * 内置智能体不可删、不可改
     */
    private Boolean isBuiltin;

    /**
     * 全局软开关
     */
    private Boolean enabled;

    /**
     * 对本人停用(≠ enabled)
     */
    private Boolean disabledByMe;

    /**
     * 绑定的对话模型 ID
     */
    private String modelId;

    /**
     * 运行模式徽章:quick-answer | smart-reasoning
     */
    private String agentMode;

    /**
     * 联网搜索徽章
     */
    private Boolean webSearchEnabled;

    /**
     * 知识库徽章:all | selected | none
     */
    private String kbSelectionMode;

    /**
     * 绑定的知识库 ID(不透明字符串数组)
     */
    private List<String> knowledgeBases;

    /**
     * 多轮徽章
     */
    private Boolean multiTurnEnabled;

    /**
     * MCP 徽章:all | selected | none
     */
    private String mcpSelectionMode;

    /**
     * 绑定的 MCP 服务 ID(不透明字符串数组)
     */
    private List<String> mcpServices;

    /**
     * Skills 徽章:all | selected | none
     */
    private String skillsSelectionMode;

    /**
     * 绑定的技能名(不透明字符串数组)
     */
    private List<String> selectedSkills;

    /**
     * 来源徽章:创建者展示名
     */
    private String creatorName;

    /**
     * 最近使用时间
     */
    private Instant lastUsedAt;

    /**
     * 创建时间
     */
    private Instant createTime;

    /**
     * 更新时间
     */
    private Instant updateTime;

    /**
     * 配置体 —— 详情接口才有,列表接口不返回
     */
    private AgentConfigVO config;
}
