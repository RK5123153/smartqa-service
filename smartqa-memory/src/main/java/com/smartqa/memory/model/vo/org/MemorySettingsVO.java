package com.smartqa.memory.model.vo.org;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 记忆设置(运行态)—— 出参(E-15 ~ E-17)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemorySettingsVO {

    /**
     * 工作区级是否启用
     */
    private Boolean workspaceEnabled;

    /**
     * 用户级是否启用
     */
    private Boolean userEnabled;

    /**
     * 实际生效状态(工作区与用户开关的合成)
     */
    private Boolean effective;

    /**
     * 写入模式:explicit_only / auto
     */
    private String writeMode;

    /**
     * 已产生的记忆条目数(本期没有条目表,恒为 0)
     */
    private Integer itemCount;

    /**
     * 最大条数
     */
    private Integer maxItems;
}
