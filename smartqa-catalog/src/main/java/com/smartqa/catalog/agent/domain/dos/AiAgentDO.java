package com.smartqa.catalog.agent.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 智能体 DO —— 对应表 {@code t_ai_agent}(库 pg_catalog)。
 *
 * <p><b>两层结构</b>(照抄 WeKnora {@code internal/types/custom_agent.go:100-130}):主表只放「展示字段」,
 * 其余配置全在 {@code config} 这一列 jsonb 里 —— 配置项有三十多个而且还在长,摊成列的话每加一项就要改表。
 *
 * <p>{@code config} 在 Java 侧用 {@link String} 存(见 {@code docs/api/BACKFILL-DB-CONVENTIONS.md} §3),
 * Service 层用 Jackson 读写;写库时 SQL 里显式 {@code CAST(#{config} AS jsonb)} —— 免得 pgjdbc 按 varchar 塞进去。
 *
 * <p>⚠️ 软删字段 {@code deleted / deleted_time} <b>手写条件</b>,不用 {@code @TableLogic}
 * (PG 的 boolean 会让 MyBatis-Plus 的逻辑删报错)。
 *
 * @see com.smartqa.catalog.agent.service.AgentService
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_ai_agent")
public class AiAgentDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 机器可读标识(全局唯一)—— 对齐 KnowledgeBaseDetailVO.code 的用法
     */
    private String code;

    /**
     * 展示名
     */
    private String name;

    private String description;

    /**
     * 头像(emoji / 图标名)
     */
    private String avatar;

    /**
     * 智能体类型:rag-qa | wiki-qa | hybrid-rag-wiki | data-analysis | custom
     */
    private String agentType;

    /**
     * 运行模式:quick-answer(RAG 直答) | smart-reasoning(ReAct 调工具)
     */
    private String agentMode;

    /**
     * 对话模型 ID(对应 t_ai_model.code)
     */
    private String modelId;

    /**
     * 重排模型 ID(对应 t_ai_model.code)
     */
    private String rerankModelId;

    /**
     * 内置智能体不可删、不可改
     */
    private Boolean isBuiltin;

    /**
     * 全局软开关
     */
    private Boolean enabled;

    /**
     * 对本人停用(≠ enabled;A-7 的 toggle 改的就是它)
     */
    private Boolean disabledByMe;

    /**
     * 配置体(jsonb)—— 序列化后的 {@code AgentConfigVO}
     */
    private String config;

    /**
     * 创建者用户 ID —— ⚠️ <b>不透明字符串</b>(与 {@code t_user.id} 同型):
     * 种子账号里有 {@code '0'} / {@code '1'},也有 {@code 'default-user'} / {@code 'u_01daf2b30b24'} 这种,
     * 用 bigint 存的话这些账号永远建不了智能体。
     */
    private String creatorUserId;

    /**
     * 创建者展示名(来源徽章)
     */
    private String creatorName;

    /**
     * 最近使用时间 ——「最近使用」tab 的排序依据
     */
    private Instant lastUsedAt;

    /**
     * 排序号
     */
    private Integer sortNo;

    /**
     * 逻辑删除标记
     */
    private Boolean deleted;

    /**
     * 逻辑删除时间
     */
    private Instant deletedTime;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;

    /**
     * 更新时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant updateTime;
}
