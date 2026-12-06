package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 配置字段的 schema —— 前端据此动态渲染表单。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class FieldSchemaVO {

    /**
     * 字段名
     */
    private String name;

    /**
     * 类型：string / number / boolean
     */
    private String type;

    /**
     * 是否必填
     */
    private Boolean required;

    /**
     * 是否敏感（是的话前端渲染成密码框，服务端也只回掩码）
     */
    private Boolean sensitive;

    private String description;

    /**
     * 默认值
     */
    private Object defaultValue;

    private Double min;

    private Double max;

    /**
     * 枚举取值
     */
    private List<String> enumValues;

    /**
     * 是否不可改
     */
    private Boolean immutable;
}
