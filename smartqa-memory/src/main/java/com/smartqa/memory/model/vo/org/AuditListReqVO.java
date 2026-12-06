package com.smartqa.memory.model.vo.org;

import lombok.Data;

/**
 * 审计日志列表 —— 入参(E-12)。
 *
 * <p>⚠️ <b>游标分页,不是页码分页</b>:{@code afterId} 是「取 id 比它更小的行」。
 */
@Data
public class AuditListReqVO {

    /**
     * 游标:取 id < afterId 的行;为空则从头取最新的
     */
    private Long afterId;

    /**
     * 一页条数(默认 20,上限 100)
     */
    private Integer limit;

    /**
     * 动作过滤(精确匹配,如 {@code org.create})
     */
    private String action;

    /**
     * 结果过滤:accepted / success / failed / partial / canceled / denied
     */
    private String outcome;

    /**
     * 操作者过滤(精确匹配 user_id)
     */
    private String actor;

    /**
     * 空间 ID(不给则查全平台的)
     */
    private Long tenantId;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}
