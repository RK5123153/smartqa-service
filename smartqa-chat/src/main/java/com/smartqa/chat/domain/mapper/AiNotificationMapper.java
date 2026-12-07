package com.smartqa.chat.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.chat.domain.dos.AiNotificationDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 站内通知 Mapper —— 对应表 {@code t_ai_notification}。
 *
 * <p>⚠️ <b>payload 是 jsonb</b>:写入必须 {@code CAST(#{payload} AS jsonb)}。
 */
public interface AiNotificationMapper extends BaseMapper<AiNotificationDO> {

    /**
     * 插入一条通知。
     *
     * <p>⚠️ id 是 bigserial(数据库生成),插完拿回自增 id 需要再查一次
     * (MyBatis 的 {@code @Insert} 对 {@code RETURNING} 映射不可靠)。
     *
     * @param row 要落库的行
     * @return 影响行数
     */
    @Insert("""
            INSERT INTO t_ai_notification (
                kind, title, content, payload, read, owner_user_id, deleted,
                create_time, update_time)
            VALUES (
                #{kind}, #{title}, #{content}, CAST(#{payload} AS jsonb), #{read},
                #{ownerUserId}, #{deleted},
                CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            """)
    int insertRow(AiNotificationDO row);

    /**
     * 通知列表(游标分页)—— 游标 = 上一页最后一行的 id。
     *
     * <p>⚠️ <b>必须带 {@code ownerUserId}</b>:不带就是「任何人可读别人的站内信」。
     *
     * @param cursor      游标(null = 从最新的一条开始)
     * @param limit       本页条数
     * @param ownerUserId 当前登录用户
     * @return 通知列表(新的在前)
     */
    @Select("""
            SELECT * FROM t_ai_notification
             WHERE deleted = false
               AND owner_user_id = #{ownerUserId}
               AND (CAST(#{cursor} AS bigint) IS NULL OR id < CAST(#{cursor} AS bigint))
             ORDER BY id DESC
             LIMIT #{limit}
            """)
    List<AiNotificationDO> listPage(@Param("cursor") Long cursor, @Param("limit") int limit,
                                    @Param("ownerUserId") Long ownerUserId);

    /**
     * 未读通知数。
     *
     * @param ownerUserId 当前登录用户
     * @return 条数
     */
    @Select("""
            SELECT COUNT(*)
              FROM t_ai_notification
             WHERE deleted = false AND read = false
               AND owner_user_id = #{ownerUserId}
            """)
    long countUnread(@Param("ownerUserId") Long ownerUserId);

    /**
     * 已读通知数。
     *
     * @param ownerUserId 当前登录用户
     * @return 条数
     */
    @Select("""
            SELECT COUNT(*)
              FROM t_ai_notification
             WHERE deleted = false AND read = true
               AND owner_user_id = #{ownerUserId}
            """)
    long countRead(@Param("ownerUserId") Long ownerUserId);

    /**
     * 待处理列表 —— 「还没人处理的活」(目前只有「等人工放行」这一种)。
     *
     * <p>⚠️ <b>跟「通知历史」分开</b>:标记已读只影响历史,不会把待处理项清掉 ——
     * 一个还没人放行的自动化,不该因为有人把通知标成已读就「没人管」了。
     *
     * @param limit       最多取多少条
     * @param ownerUserId 当前登录用户
     * @return 待处理通知(新的在前)
     */
    @Select("""
            SELECT * FROM t_ai_notification
             WHERE deleted = false
               AND read = false
               AND kind = 'automation_approval'
               AND owner_user_id = #{ownerUserId}
             ORDER BY id DESC
             LIMIT #{limit}
            """)
    List<AiNotificationDO> listPending(@Param("limit") int limit, @Param("ownerUserId") Long ownerUserId);

    /**
     * 全部标为已读。
     *
     * <p>⚠️ <b>「待审批」那一类不动</b>(照搬 WeKnora 的 "Pending work is separate"):
     * 「标记已读」清的是<b>通知历史</b>,不是<b>还没人处理的活</b> ——
     * 一个还没人放行的自动化,不该因为有人把通知标成已读就「没人管」了。
     *
     * @param ownerUserId 当前登录用户
     * @return 影响行数
     */
    @Update("""
            UPDATE t_ai_notification SET
                read = true,
                update_time = CURRENT_TIMESTAMP
            WHERE deleted = false
              AND read = false
              AND kind <> 'automation_approval'
              AND owner_user_id = #{ownerUserId}
            """)
    int markAllRead(@Param("ownerUserId") Long ownerUserId);

    /**
     * 取一条通知(不算软删的行)。
     *
     * @param id 通知 ID
     * @return 通知;不存在时 null
     */
    @Select("""
            SELECT * FROM t_ai_notification
             WHERE id = #{id} AND deleted = false
            """)
    AiNotificationDO selectAlive(@Param("id") Long id);

    /**
     * 墓碑软删一批通知 —— {@code POST /v1/notifications/delete} 用。
     *
     * <p>⚠️ <b>必须带 {@code ownerUserId}</b>:不带就是「任何人传别人的通知 id 就能删掉别人的站内信」。
     * 归属对不上的行不会被删 —— 调用方拿到的影响行数小于请求条数即说明有行不属于本人。
     *
     * <p>⚠️ <b>空列表必须由调用方挡住</b>:MyBatis 的 {@code foreach} 在空集合上会拼出
     * {@code IN ()} 这种非法 SQL,直接报语法错而不是「删了 0 条」。
     *
     * @param ids         要删的通知 ID(非空)
     * @param ownerUserId 当前登录用户
     * @return 影响行数
     */
    @Update("""
            <script>
            UPDATE t_ai_notification SET
                deleted = true,
                update_time = CURRENT_TIMESTAMP
            WHERE deleted = false
              AND owner_user_id = #{ownerUserId}
              AND id IN
              <foreach item="id" collection="ids" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    int softDeleteByIds(@Param("ids") List<Long> ids, @Param("ownerUserId") Long ownerUserId);
}
