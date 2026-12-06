package com.smartqa.chat.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 自动化任务 DO —— 对应表 {@code t_ai_automation}。
 *
 * <p>「自动化任务」= 一条「到点就跑的指令」:名字、指令、触发条件(cron / 一次性)、
 * 一堆策略字段(错过怎么办 / 上次没跑完怎么办 / 要不要人工确认 / 连续失败要不要自动暂停)。
 *
 * <p>⚠️ <b>id 是 uuid 字符串,不是数字</b>:WeKnora 就是 UUID,前端
 * {@code AutomationVO.id} 也是 {@code string}(契约 §6.1)。所以 Java 侧用 {@link String},
 * {@link IdType#INPUT} —— id 由应用自己生成(UUID.randomUUID()),不让数据库生成,
 * 免得「插完再查一次」这种多一次往返(而且 {@code @Insert} 里写 RETURNING 不可靠)。
 *
 * <p>⚠️ <b>{@code trigger} / {@code limits} 是 jsonb,Java 侧用 String 存</b>:
 * pgjdbc 不肯把 varchar 隐式转成 jsonb,所以写入必须 {@code CAST(#{trigger} AS jsonb)};
 * 读出来用 {@code rs.getString()} 拿到的就是 JSON 文本。
 *
 * <p>⚠️ <b>时间字段用 {@link Instant} 而不是 {@code LocalDateTime}</b>:列是 {@code timestamptz}
 * (带时区),pgjdbc 明确拒绝把它转成 {@code LocalDateTime}(理由同
 * {@code com.smartqa.memory.domain.dos.ChatDO})。
 *
 * <p>⚠️ <b>软删不用 {@code @TableLogic}</b>:MyBatis-Plus 会把删除值当 String 参数拼进 SQL,
 * PostgreSQL 里 {@code boolean = character varying} 直接报类型错。条件一律手写 {@code deleted = false}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_ai_automation")
public class AiAutomationDO {

    /**
     * 主键(UUID 字符串,应用侧生成)
     */
    @TableId(type = IdType.INPUT)
    private String id;

    /**
     * 机器可读编码(唯一索引 uk_ai_automation_code)
     */
    private String code;

    /**
     * 任务名(同名的活任务不许并存 → 20052)
     */
    private String name;

    /**
     * 备注
     */
    private String description;

    /**
     * 是否启用(false = 已暂停)
     */
    private Boolean enabled;

    /**
     * 跑这条指令用哪个模型 —— 不透明字符串(跨服务,不建外键)
     */
    private String modelId;

    /**
     * 指令正文 —— 支持 {{now}} / {{last_run_at}} 等占位符
     */
    private String instruction;

    /**
     * 触发条件(jsonb):{type, expr, at, timezone}
     */
    private String trigger;

    /**
     * 会话模式:per_run(每次运行开新会话) / persistent(复用固定会话)
     */
    private String sessionMode;

    /**
     * persistent 模式下的固定会话 ID
     */
    private String persistentSessionId;

    /**
     * 是否把上一次的产出带进这一次
     */
    private Boolean carryLastResult;

    /**
     * 错过策略:skip(默认,跳过) / run_once(补跑一次)
     */
    private String misfirePolicy;

    /**
     * 重叠策略:skip(默认,跳过) / queue(排队)
     */
    private String overlapPolicy;

    /**
     * 权限档位:read_only / confirm / auto_write
     */
    private String accessLevel;

    /**
     * 审批超时(分钟)
     */
    private Integer approvalTimeoutMinutes;

    /**
     * 运行限制(jsonb):{maxDurationMinutes}
     */
    private String limits;

    /**
     * 成功时是否发站内通知
     */
    private Boolean notifyOnSuccess;

    /**
     * 下次触发时间 —— 卡片底「下次运行」
     */
    private Instant nextRunAt;

    /**
     * 上次运行时间
     */
    private Instant lastRunAt;

    /**
     * 上次成功时间
     */
    private Instant lastSuccessAt;

    /**
     * 上次运行的状态(8 值枚举,空串 = 从未跑过)
     */
    private String lastRunStatus;

    /**
     * 当前活跃运行的状态(queued / running / awaiting_approval)
     */
    private String activeRunStatus;

    /**
     * 连续失败次数 —— 到阈值自动暂停
     */
    private Integer consecutiveFailures;

    /**
     * 暂停原因文案(卡片上显示)
     */
    private String pausedReason;

    /**
     * 归属用户(本项目还没接鉴权,一律 null)
     */
    private Long ownerUserId;

    /**
     * 软删标记
     */
    private Boolean deleted;

    /**
     * 软删时间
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
