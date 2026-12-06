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
 * 空间成员 DO —— 对应表 {@code t_member}。
 *
 * <p>模型第三层:<b>成员的单位是「用户」</b>(不是空间)—— 一行 = 某个用户在某个空间里的
 * 一份成员身份({@code tenant_id} + {@code user_id} 唯一)。
 *
 * <p>角色只有三档:{@code admin} / {@code editor} / {@code viewer}(照搬 WeKnora)。
 *
 * <p>⚠️ 时间字段用 {@link Instant};软删手写 {@code deleted = false},不用 {@code @TableLogic}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_member")
public class MemberDO {

    /**
     * 成员记录 ID(自增)
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 所属空间 ID
     */
    private Long tenantId;

    /**
     * 用户 ID
     */
    private String userId;

    /**
     * 用户名
     */
    private String username;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 头像
     */
    private String avatar;

    /**
     * 角色:admin / editor / viewer
     */
    private String role;

    /**
     * 状态:active / invited / suspended
     */
    private String status;

    /**
     * 邀请人
     */
    private String invitedBy;

    /**
     * 加入时间
     */
    private Instant joinedAt;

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
}
