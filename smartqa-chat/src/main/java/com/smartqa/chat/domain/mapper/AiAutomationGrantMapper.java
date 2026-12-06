package com.smartqa.chat.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.chat.domain.dos.AiAutomationGrantDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 自动化授权 Mapper —— 对应表 {@code t_ai_automation_grant}。
 *
 * <p>⚠️ 撤销是<b>软删</b>:唯一索引 {@code uk_ai_automation_grant} 带
 * {@code WHERE (deleted = false)},所以撤销之后同一个 {@code grant_key} 可以重新建。
 */
public interface AiAutomationGrantMapper extends BaseMapper<AiAutomationGrantDO> {

    /**
     * 插入一条授权。
     *
     * @param row 要落库的行
     * @return 影响行数
     */
    @Insert("""
            INSERT INTO t_ai_automation_grant (
                id, automation_id, grant_key, label, risk, prompt_id, lapse, last_used_at,
                deleted, create_time, update_time)
            VALUES (
                CAST(#{id} AS uuid), CAST(#{automationId} AS uuid), #{grantKey}, #{label}, #{risk},
                #{promptId}, #{lapse}, #{lastUsedAt},
                #{deleted}, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    int insertRow(AiAutomationGrantDO row);

    /**
     * 列出某个自动化的全部有效授权。
     *
     * @param automationId 自动化 ID
     * @return 授权列表(新的在前)
     */
    @Select("""
            SELECT * FROM t_ai_automation_grant
             WHERE deleted = false
               AND automation_id = CAST(#{automationId} AS uuid)
             ORDER BY create_time DESC, id DESC
            """)
    List<AiAutomationGrantDO> listByAutomation(@Param("automationId") String automationId);

    /**
     * 取一条授权(不算软删的行)。
     *
     * @param id 授权 ID
     * @return 授权;不存在时 null
     */
    @Select("""
            SELECT * FROM t_ai_automation_grant
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    AiAutomationGrantDO selectAlive(@Param("id") String id);

    /**
     * 按 (自动化, 授权键) 查一条 —— 「这个键是不是已经有了」。
     *
     * @param automationId 自动化 ID
     * @param grantKey     授权键
     * @return 授权;不存在时 null
     */
    @Select("""
            SELECT * FROM t_ai_automation_grant
             WHERE deleted = false
               AND automation_id = CAST(#{automationId} AS uuid)
               AND grant_key = CAST(#{grantKey} AS text)
             LIMIT 1
            """)
    AiAutomationGrantDO selectByKey(@Param("automationId") String automationId,
                                    @Param("grantKey") String grantKey);

    /**
     * 撤销授权(软删)。
     *
     * @param id 授权 ID
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation_grant SET
                deleted = true,
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int softDelete(@Param("id") String id);

    /**
     * 标记「这条授权刚被用过」。
     *
     * @param id 授权 ID
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_automation_grant SET
                last_used_at = CURRENT_TIMESTAMP,
                update_time = CURRENT_TIMESTAMP
            WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int touchLastUsed(@Param("id") String id);
}
