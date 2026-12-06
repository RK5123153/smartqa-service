package com.smartqa.memory.model.vo.org;

import lombok.Data;

/**
 * 搜索可加入的组织 —— 入参(D-13)。
 */
@Data
public class OrgSearchReqVO {

    /**
     * 关键字(组织名 / 描述模糊匹配)
     */
    private String q;

    /**
     * 最多返回几条(默认 20,上限 100)
     */
    private Integer limit;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}
