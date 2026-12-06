package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 只要一个技能目录 ID 的请求体。
 */
@Data
public class SkillCatalogIdReqVO {

    @NotBlank(message = "技能 ID 不能为空")
    private String catalogId;
}
