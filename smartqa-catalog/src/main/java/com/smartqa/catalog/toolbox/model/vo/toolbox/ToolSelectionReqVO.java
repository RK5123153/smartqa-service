package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 工具启停选择的入参 —— {@code POST /v13/toolbox/tools/selection}。
 *
 * <p>⚠️ 前端已有类型 {@code ToolsSelection}（A 类）：值是 {@code all} / {@code none} /
 * 逗号分隔的工具名，一个字都不许改。
 */
@Data
public class ToolSelectionReqVO {

    /**
     * all / none / 逗号分隔的工具名
     */
    @NotBlank(message = "工具选择不能为空")
    private String tools;
}
