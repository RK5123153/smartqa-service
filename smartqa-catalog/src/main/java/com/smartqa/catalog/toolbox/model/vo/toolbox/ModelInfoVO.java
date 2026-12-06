package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 模型出参 —— 和前端已有的 {@code ModelInfo} 类型<b>一字不差</b>（A 类字段）。
 *
 * <p>⚠️ 这里<b>没有 apiKey</b>：密钥走凭据子资源（{@code /v13/models/credential/update}），
 * 列表 / 详情永远不回显。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ModelInfoVO {

    /**
     * 模型 ID
     */
    private String code;

    /**
     * 展示名
     */
    private String name;

    /**
     * provider 名
     */
    private String provider;

    /**
     * 说明
     */
    private String description;

    /**
     * 是否支持联网搜索
     */
    private Boolean webSearch;
}
