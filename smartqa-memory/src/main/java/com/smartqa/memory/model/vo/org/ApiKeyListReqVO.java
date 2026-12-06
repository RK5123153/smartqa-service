package com.smartqa.memory.model.vo.org;

import lombok.Data;

/**
 * API 密钥列表 —— 入参(E-8)。
 */
@Data
public class ApiKeyListReqVO {

    /**
     * 作用域过滤:tenant / platform;为空则两个都列
     */
    private String scopeType;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}
