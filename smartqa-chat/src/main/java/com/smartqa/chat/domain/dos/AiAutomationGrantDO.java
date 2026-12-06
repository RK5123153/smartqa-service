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
 * 自动化授权 DO —— 对应表 {@code t_ai_automation_grant}。
 *
 * <p>「这条自动化被批准可以干某件事」的凭证:access_level='confirm' 的任务要等一条授权才放行。
 *
 * <p>⚠️ <b>id 是 uuid 字符串</b>(理由同 {@link AiAutomationDO})。
 *
 * <p>⚠️ 撤销是<b>软删</b>(deleted=true),所以唯一索引带 {@code WHERE (deleted = false)} ——
 * 撤销之后同一个 grant_key 可以重新建。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_ai_automation_grant")
public class AiAutomationGrantDO {

    /**
     * 主键(UUID 字符串,应用侧生成)
     */
    @TableId(type = IdType.INPUT)
    private String id;

    /**
     * 属于哪个自动化
     */
    private String automationId;

    /**
     * 授权键(同一个自动化下唯一)
     */
    private String grantKey;

    /**
     * 授权的展示名
     */
    private String label;

    /**
     * 风险档位
     */
    private String risk;

    /**
     * 关联的 prompt ID(审批放行时用)
     */
    private String promptId;

    /**
     * 过期时间(null = 不过期)
     */
    private Instant lapse;

    /**
     * 最后一次被使用的时间
     */
    private Instant lastUsedAt;

    /**
     * 软删标记
     */
    private Boolean deleted;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;

    /**
     * 更新时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant updateTime;
}
