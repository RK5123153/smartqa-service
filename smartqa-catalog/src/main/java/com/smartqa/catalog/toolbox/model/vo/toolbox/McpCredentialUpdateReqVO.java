package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

/**
 * 凭据子资源的写入入参 —— {@code POST /v13/toolbox/mcp-service/credential/update}。
 *
 * <p>⚠️ 这是<b>唯一</b>能写密钥的入口（主表的 body 里不写密钥）。
 */
@Data
public class McpCredentialUpdateReqVO {

    /**
     * 属主服务 ID
     */
    @NotBlank(message = "服务 ID 不能为空")
    private String id;

    /**
     * 字段名 → 密钥明文（服务端立刻加密落库，响应里只回 configured / masked）
     */
    private Map<String, String> body;
}
