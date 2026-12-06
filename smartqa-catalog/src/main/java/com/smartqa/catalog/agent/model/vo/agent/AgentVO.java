package com.smartqa.catalog.agent.model.vo.agent;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

/**
 * 智能体列表项 / 详情共用的<b>展示形状</b>。
 *
 * <p>字段名是<b>定死的</b>(前端 {@code src/types/} 下原本一个智能体类型都没有,
 * 前端会照这份契约实现)—— 改名字就是两边对不上。
 *
 * <p>来源:WeKnora {@code frontend/src/api/agent/index.ts}(见
 * {@code .ai-memory/20261205/scout-frontend.md} §6.1.1),逐字段对应。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentVO {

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
     * <b>对本人停用</b>(≠ {@code enabled})—— A-7 的 toggle 改的就是它。
     *
     * <p>依据 WeKnora {@code api/agent/index.ts:190-193} 的 {@code disabled_by_me}:
     * 用户停用一个智能体,影响的是<b>他自己</b>的列表,不是把智能体从全局下架。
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
     * 最近使用时间 ——「最近使用」tab 的排序依据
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
}
