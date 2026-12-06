package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 技能目录项 —— {@code POST /v13/toolbox/skill/catalog/list} 的返回体。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SkillCatalogItemVO {

    /**
     * 技能 ID（字符串形态）
     */
    private String id;

    private String name;

    private String version;

    private String description;

    /**
     * 包体摘要
     */
    private String bundleSha256;

    private String createTime;

    private String updateTime;

    /**
     * 这个技能装到了哪些沙箱配置上
     */
    private List<SkillInstallVO> installations;
}
