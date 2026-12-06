package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 只要一个 id 的请求体 —— 详情 / 删除 / 工具清单 / 凭据操作共用。
 */
@Data
public class McpServiceIdReqVO {

    /**
     * 服务 ID
     */
    @NotBlank(message = "服务 ID 不能为空")
    private String id;
}
