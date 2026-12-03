package com.smartqa.common.api;

import java.util.List;

/**
 * 模型清单响应 —— <b>跨服务契约</b>。
 *
 * @param models 启用中的模型清单
 */
public record CatalogModelsResponse(List<CatalogModel> models) {

    /**
     * 空清单。
     */
    public static CatalogModelsResponse empty() {
        return new CatalogModelsResponse(List.of());
    }
}
