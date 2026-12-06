package com.smartqa.memory.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.memory.domain.dos.UserSettingDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 用户设置 Mapper —— 对应表 {@code t_user_setting}。
 *
 * <p>写用 {@code ON CONFLICT … DO UPDATE}:不写 {@code RETURNING id}(MyBatis 的
 * {@code @Insert} 对 RETURNING 映射不可靠,实测拿回来是 -1)。
 */
public interface UserSettingMapper extends BaseMapper<UserSettingDO> {

    /**
     * 按 (作用域, 作用域 ID, 设置键) 查一份设置。
     */
    @Select("""
            SELECT id, scope_type, scope_id, setting_key, setting_value::text AS setting_value,
                   deleted, create_time, update_time
              FROM t_user_setting
             WHERE scope_type = CAST(#{scopeType} AS text)
               AND scope_id = CAST(#{scopeId} AS text)
               AND setting_key = CAST(#{settingKey} AS text)
               AND deleted = false
             LIMIT 1
            """)
    UserSettingDO selectByKey(@Param("scopeType") String scopeType,
                              @Param("scopeId") String scopeId,
                              @Param("settingKey") String settingKey);

    /**
     * 列某个作用域下的全部设置。
     */
    @Select("""
            SELECT id, scope_type, scope_id, setting_key, setting_value::text AS setting_value,
                   deleted, create_time, update_time
              FROM t_user_setting
             WHERE scope_type = CAST(#{scopeType} AS text)
               AND scope_id = CAST(#{scopeId} AS text)
               AND deleted = false
             ORDER BY setting_key ASC
            """)
    List<UserSettingDO> listByScope(@Param("scopeType") String scopeType,
                                    @Param("scopeId") String scopeId);

    /**
     * 写一份设置 —— 存在就更新,不存在就插入。
     */
    @Insert("""
            INSERT INTO t_user_setting
                   (scope_type, scope_id, setting_key, setting_value, deleted, create_time, update_time)
            VALUES (CAST(#{scopeType} AS text), CAST(#{scopeId} AS text),
                    CAST(#{settingKey} AS text), CAST(#{settingValue} AS jsonb),
                    false, now(), now())
            ON CONFLICT (scope_type, scope_id, setting_key)
            WHERE (deleted = false)
            DO UPDATE SET setting_value = EXCLUDED.setting_value, update_time = now()
            """)
    int upsertSetting(UserSettingDO setting);
}
