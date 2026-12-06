package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.Data;

/**
 * 技能清单入参 —— 可按沙箱配置过滤。
 */
@Data
public class SkillListReqVO {

    /**
     * 沙箱配置 ID（不给 = 全部）
     */
    private String sandboxConfigId;
}
