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
 * 站内通知 DO —— 对应表 {@code t_ai_notification}。
 *
 * <p>自动化成功 / 失败 / 待审批 / 被暂停,这四类事件的站内信。
 *
 * <p>⚠️ <b>id 是 bigserial</b>(通知是纯追加的,不像自动化那样要跨服务引用),
 * 所以 Java 侧用 {@link Long} + {@link IdType#AUTO}(和库里其它 bigserial 表一致)。
 *
 * <p>⚠️ <b>{@code payload} 是 jsonb</b>:Java 侧用 String,写入必须 {@code CAST(#{payload} AS jsonb)}。
 *
 * <p>⚠️ 列名 {@code read} 是 PG 的保留-ish 词但不是关键字;MyBatis-Plus 生成
 * {@code SELECT ... read ...} 没问题,但手写 SQL 时统一写成 {@code read} 不加引号即可(PG 允许)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_ai_notification")
public class AiNotificationDO {

    /**
     * 主键(bigserial,数据库生成)
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 通知种类:automation_success / automation_failed / automation_approval / automation_paused
     */
    private String kind;

    /**
     * 标题
     */
    private String title;

    /**
     * 正文
     */
    private String content;

    /**
     * 附加数据(jsonb):放 automationId / runId 之类
     */
    private String payload;

    /**
     * 是否已读
     */
    private Boolean read;

    /**
     * 归属用户(本项目还没接鉴权,一律 null)
     */
    private Long ownerUserId;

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
