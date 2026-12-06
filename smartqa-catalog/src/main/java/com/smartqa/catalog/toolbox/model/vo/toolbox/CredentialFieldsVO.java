package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 凭据子资源的返回体 —— {@code { fields: { 字段名: {configured, masked} } } }。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CredentialFieldsVO {

    /**
     * 字段名 → 状态
     */
    private Map<String, CredentialFieldVO> fields;
}
