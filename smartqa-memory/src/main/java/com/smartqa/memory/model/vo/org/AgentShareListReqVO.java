package com.smartqa.memory.model.vo.org;

import com.smartqa.common.model.common.BasePageQuery;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * 组织共享的智能体列表 —— 入参(D-20 / A-14,同一个接口)。
 *
 * <p>⚠️ 没有 {@code @Builder}(父类分页字段会被静默丢掉)。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class AgentShareListReqVO extends BasePageQuery {

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String id;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}
