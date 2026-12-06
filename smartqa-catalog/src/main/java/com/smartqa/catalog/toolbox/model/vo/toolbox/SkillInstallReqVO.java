package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 技能安装入参 —— 把一个技能装到一批沙箱配置上。
 */
@Data
public class SkillInstallReqVO {

    /**
     * 技能目录 ID
     */
    @NotBlank(message = "技能 ID 不能为空")
    private String catalogId;

    /**
     * 装到哪些沙箱配置上
     */
    private List<String> sandboxConfigIds;

    /**
     * 沙箱配置 ID → 名称（省一次查表；没给就只记 ID）
     */
    private Map<String, String> sandboxConfigNames;
}
