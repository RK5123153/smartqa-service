package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 助手偏好 —— 入参(E-14)。
 */
@Data
public class AssistantSettingsReqVO {

    /**
     * 助手显示名 —— <b>必填,空串会被拒(10001)</b>。
     *
     * <p>⚠️ 原注释写的是「空串 = 用默认名」,和 {@code @NotBlank} 直接矛盾。
     * 以校验为准:后端<b>没有任何「默认名」兜底逻辑</b> —— {@code getAssistant} 读到什么就返什么,
     * {@code saveAssistant} 存什么就是什么。所以「空串 = 用默认名」从来就没实现过,注释是错的。
     * 这里保留 {@code @NotBlank}、改掉注释,理由:
     * <ul>
     *   <li>放开空串会让显示名真的变成空白(没有兜底名可回落),比一句明确的校验错误更糟;</li>
     *   <li>要实现「默认名」得先定义默认名是什么 —— 那是产品决策,不该由后端悄悄定;</li>
     *   <li>前端已按「非空」实现(保存前拦空串并提示填一个具体的名字),放开反而要连带改前端。</li>
     * </ul>
     */
    @NotBlank(message = "显示名不能为空")
    private String displayName;

    /**
     * 权限上限:read_only / confirm / auto_write
     */
    @NotBlank(message = "权限上限不能为空")
    @Pattern(regexp = "read_only|confirm|auto_write", message = "权限上限只能是 read_only / confirm / auto_write")
    private String maxAccessLevel;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}
