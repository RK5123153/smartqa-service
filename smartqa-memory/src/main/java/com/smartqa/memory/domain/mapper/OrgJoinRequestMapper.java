package com.smartqa.memory.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.memory.domain.dos.OrgJoinRequestDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 加入组织 / 角色升级申请 Mapper —— 对应表 {@code t_org_join_request}。
 *
 * <p>⚠️ {@code organization_id} 与 {@code id} 都是 uuid 列,比对一律 CAST。
 */
public interface OrgJoinRequestMapper extends BaseMapper<OrgJoinRequestDO> {

    /**
     * 申请列表(分页)—— 可按状态过滤(默认只看待审)。
     */
    @Select("""
            SELECT * FROM t_org_join_request
             WHERE organization_id = CAST(#{organizationId} AS uuid) AND deleted = false
               AND (CAST(#{status} AS text) IS NULL OR status = CAST(#{status} AS text))
             ORDER BY create_time DESC, id DESC
             LIMIT #{limit} OFFSET #{offset}
            """)
    List<OrgJoinRequestDO> listByOrg(@Param("organizationId") String organizationId,
                                     @Param("status") String status,
                                     @Param("limit") int limit,
                                     @Param("offset") long offset);

    /**
     * 申请总数 —— 过滤条件必须和 {@link #listByOrg} 一致。
     */
    @Select("""
            SELECT count(*) FROM t_org_join_request
             WHERE organization_id = CAST(#{organizationId} AS uuid) AND deleted = false
               AND (CAST(#{status} AS text) IS NULL OR status = CAST(#{status} AS text))
            """)
    long countByOrg(@Param("organizationId") String organizationId, @Param("status") String status);

    /**
     * 按 ID 查一条申请。
     */
    @Select("""
            SELECT * FROM t_org_join_request
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    OrgJoinRequestDO selectById(@Param("id") String id);

    /**
     * 查某人在某组织下同类型的<b>待审</b>申请(防止重复提交)。
     */
    @Select("""
            SELECT * FROM t_org_join_request
             WHERE organization_id = CAST(#{organizationId} AS uuid)
               AND user_id = #{userId}
               AND request_type = CAST(#{requestType} AS text)
               AND status = 'pending' AND deleted = false
             ORDER BY create_time DESC
             LIMIT 1
            """)
    OrgJoinRequestDO selectPending(@Param("organizationId") String organizationId,
                                   @Param("userId") String userId,
                                   @Param("requestType") String requestType);

    /**
     * 插入一条申请 —— uuid 主键由应用侧给。
     */
    @Insert("""
            INSERT INTO t_org_join_request
                   (id, organization_id, user_id, username, email, message, request_type,
                    prev_role, requested_role, status, reviewed_at, reviewed_by, deleted,
                    create_time, update_time)
            VALUES (CAST(#{id} AS uuid), CAST(#{organizationId} AS uuid), #{userId}, #{username},
                    #{email}, #{message}, #{requestType}, #{prevRole}, #{requestedRole},
                    #{status}, CAST(#{reviewedAt} AS timestamptz), #{reviewedBy}, false, now(), now())
            """)
    int insertJoinRequest(OrgJoinRequestDO request);

    /**
     * 审批一条申请 —— 只改状态相关列。
     */
    @Update("""
            UPDATE t_org_join_request
               SET status      = COALESCE(CAST(#{status} AS text), status),
                   reviewed_at = COALESCE(CAST(#{reviewedAt} AS timestamptz), reviewed_at),
                   reviewed_by = COALESCE(#{reviewedBy}, reviewed_by),
                   message     = COALESCE(#{message}, message),
                   update_time = now()
             WHERE id = CAST(#{id} AS uuid) AND deleted = false
            """)
    int reviewJoinRequest(OrgJoinRequestDO request);
}
