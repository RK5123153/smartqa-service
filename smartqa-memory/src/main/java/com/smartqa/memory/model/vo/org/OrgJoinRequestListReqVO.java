package com.smartqa.memory.model.vo.org;

import com.smartqa.common.model.common.BasePageQuery;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * 加入申请列表 —— 入参(D-16)。
 *
 * <p>⚠️ 没有 {@code @Builder}(父类分页字段会被静默丢掉)。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class OrgJoinRequestListReqVO extends BasePageQuery {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 状态过滤:pending / approved / rejected / canceled;为空则全部
     */
    private String status;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}
