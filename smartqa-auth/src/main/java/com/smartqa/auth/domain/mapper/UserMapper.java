package com.smartqa.auth.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.auth.domain.dos.UserDO;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 登录用户 Mapper —— 对应表 {@code t_user}。
 *
 * <p>⚠️ <b>不要写名叫 {@code selectById} 的方法</b>:{@link BaseMapper} 已经有
 * {@code selectById(Serializable)},同名会让 MyBatis 注册两个同 ID 的语句,启动直接报
 * 「Mapped Statements collection already contains value」。所以这里叫 {@link #selectByUserId}。
 *
 * <p>⚠️ 软删不用 {@code @TableLogic},条件手写 {@code deleted = false}。
 */
public interface UserMapper extends BaseMapper<UserDO> {

    /**
     * 按登录名查(大小写不敏感 —— 登录名不该因为大小写不同就当成两个人)。
     */
    @Select("""
            SELECT * FROM t_user
             WHERE lower(username) = lower(#{username}) AND deleted = false
             LIMIT 1
            """)
    UserDO selectByUsername(@Param("username") String username);

    /**
     * 按用户 ID 查。
     */
    @Select("""
            SELECT * FROM t_user
             WHERE id = #{id} AND deleted = false
             LIMIT 1
            """)
    UserDO selectByUserId(@Param("id") String id);

    /**
     * 改密码 + 清掉「必须改密」标记。
     *
     * @return 影响行数(0 = 用户不存在或已软删)
     */
    @Update("""
            UPDATE t_user
               SET password_hash = #{passwordHash},
                   must_change_password = #{mustChangePassword},
                   update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int updatePassword(@Param("id") String id,
                       @Param("passwordHash") String passwordHash,
                       @Param("mustChangePassword") boolean mustChangePassword);

    /**
     * 记一次登录时间。
     */
    @Update("""
            UPDATE t_user
               SET last_login_at = now(), update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int touchLastLogin(@Param("id") String id);
}
