package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

/**
 * 技能安装记录 —— 一个技能装到某个沙箱配置上的状态。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SkillInstallVO {

    /**
     * 技能 ID
     */
    private String skillId;

    /**
     * 装到哪个沙箱配置上
     */
    private String sandboxConfigId;

    private String sandboxConfigName;

    private String sandboxType;

    /**
     * 安装状态：pending / installed / failed
     */
    private String status;

    private Boolean enabled;

    /**
     * 装失败的原因
     */
    private String error;

    private String version;

    private String bundleSha256;

    /**
     * 沙箱侧实际在跑的版本
     */
    private Map<String, String> served;

    private String updateTime;
}
