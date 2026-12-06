package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 技能包里的一个文件。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SkillFileVO {

    /**
     * 相对路径
     */
    private String path;

    /**
     * 字节数
     */
    private Long size;
}
