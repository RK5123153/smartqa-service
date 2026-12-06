package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 技能注册的结果。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SkillRegisterResultVO {

    private String id;

    private String name;

    private String version;

    private String description;
}
