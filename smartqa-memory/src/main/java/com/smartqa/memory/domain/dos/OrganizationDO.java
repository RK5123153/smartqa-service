package com.smartqa.memory.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 组织 DO —— 对应表 {@code t_organization}。
 *
 * <p>模型的第一层:组织 → 空间({@link TenantDO}) → 成员({@link MemberDO})。
 *
 * <p>⚠️ <b>{@code id} 是 uuid,不是自增</b>:主键由应用侧生成({@code UUID.randomUUID()}),
 * 所以 {@link IdType#INPUT}(MyBatis-Plus 不自动填),SQL 里比对时必须写成
 * {@code id = CAST(#{id} AS uuid)} —— 直接 {@code id = #{id}} 会报
 * {@code operator does not exist: uuid = character varying}。
 *
 * <p>⚠️ <b>时间字段用 {@link Instant}</b>:列是 {@code timestamptz},pgjdbc 拒绝转
 * {@code LocalDateTime}。
 *
 * <p>⚠️ <b>软删没用 {@code @TableLogic}</b>:PG 的 {@code boolean} 列和 MyBatis-Plus
 * 的逻辑删除(String 参数)对不上,条件一律手写 {@code deleted = false}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_organization")
public class OrganizationDO {

    /**
     * 组织 ID(UUID,由应用侧生成)
     */
    @TableId(type = IdType.INPUT)
    private String id;

    /**
     * 机器可读稳定标识(唯一)
     */
    private String code;

    /**
     * 组织名
     */
    private String name;

    /**
     * 组织描述
     */
    private String description;

    /**
     * 组织头像
     */
    private String avatar;

    /**
     * 创建者(组织 owner)的用户 ID
     */
    private String ownerUserId;

    /**
     * owner 所属的空间 ID
     */
    private Long ownerTenantId;

    /**
     * 邀请码(可空;生成后带有效期)
     */
    private String inviteCode;

    /**
     * 邀请码过期时间
     */
    private Instant inviteCodeExpiresAt;

    /**
     * 邀请码有效天数(0 = 永不过期)
     */
    private Integer inviteCodeValidityDays;

    /**
     * 加入组织是否需要审批
     */
    private Boolean requireApproval;

    /**
     * 是否可被搜索到
     */
    private Boolean searchable;

    /**
     * 成员上限(0 = 不限)
     */
    private Integer memberLimit;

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
     * 更新时间
     */
    private Instant updateTime;

    // ────────────────────────────────────────────────────────────
    // 以下 3 个是<b>查询时算出来的聚合值</b>,不是表里的列。
    // 列表 SQL 里用子查询带出来(SELECT * 时它们是 null,属正常)。
    // ────────────────────────────────────────────────────────────

    /**
     * 成员数(卡片徽章 1)
     */
    private Integer memberCount;

    /**
     * 共享到本组织的智能体数(卡片徽章 3)
     */
    private Integer agentShareCount;

    /**
     * 待审的加入申请数(待审徽章)
     */
    private Integer pendingJoinRequestCount;
}
