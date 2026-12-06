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
 * 用户设置 DO —— 对应表 {@code t_user_setting}。
 *
 * <p>一份设置 = (作用域类型, 作用域 ID, 设置键) 三元组,值放 jsonb。
 * 覆盖三块:系统设置({@code system})、助手偏好({@code user})、记忆配置({@code user})。
 *
 * <p>⚠️ {@code setting_value} 是 jsonb 列,DO 里用 {@link String} 存 JSON 文本。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_user_setting")
public class UserSettingDO {

    /**
     * 设置记录 ID(自增)
     */
    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 作用域类型:system / tenant / user
     */
    private String scopeType;

    /**
     * 作用域 ID(系统级为空串)
     */
    private String scopeId;

    /**
     * 设置键
     */
    private String settingKey;

    /**
     * 设置值(JSON 对象文本)
     */
    private String settingValue;

    /**
     * 软删标记
     */
    private Boolean deleted;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;

    /**
     * 更新时间
     */
    private Instant updateTime;
}
