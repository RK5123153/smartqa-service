package com.smartqa.memory.model.vo.org;

import com.smartqa.common.model.common.BasePageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * 空间成员列表 —— 入参(E-3)。
 *
 * <p>⚠️ 没有 {@code @Builder}(父类分页字段会被静默丢掉)。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class MemberListReqVO extends BasePageQuery {

    /**
     * 关键字(email / 用户名模糊匹配)
     */
    private String q;

    /**
     * 空间 ID(不给就用「当前空间」)
     */
    private Long tenantId;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}
