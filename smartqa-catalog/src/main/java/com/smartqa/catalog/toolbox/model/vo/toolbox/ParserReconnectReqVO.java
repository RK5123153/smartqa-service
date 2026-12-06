package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 重连 docreader 的入参 —— {@code POST /v1/engines/parser/reconnect}。
 */
@Data
public class ParserReconnectReqVO {

    /**
     * 要连的 docreader 地址
     */
    @NotBlank(message = "地址不能为空")
    private String addr;
}
