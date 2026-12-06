package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 移除组织成员 —— 入参(D-9)。
 *
 * <p>成员身份是 (组织, 空间) 元组,所以 {@code tenantId} 是主定位;
 * 也支持直接给 {@code userId}(两个都传时以 {@code userId} 优先)。
 */
@Data
public class OrgMemberDeleteReqVO {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 成员所在空间 ID
     */
    private Long tenantId;

    /**
     * 成员用户 ID(可选)
     */
    private String userId;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}
