package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 技能注册入参 —— 按 URL 拉一个技能包下来登记进目录。
 */
@Data
public class SkillRegisterReqVO {

    /**
     * 技能包地址（http/https）
     */
    @NotBlank(message = "技能包地址不能为空")
    private String source;
}
