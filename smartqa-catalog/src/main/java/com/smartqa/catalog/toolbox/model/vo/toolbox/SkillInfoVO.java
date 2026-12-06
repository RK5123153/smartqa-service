package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个技能的简要信息（名字 + 说明）。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SkillInfoVO {

    private String name;

    private String description;
}
