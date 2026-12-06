package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 技能清单 —— {@code POST /v13/toolbox/skill/list} 的返回体。
 *
 * <p>⚠️ {@code skillsAvailable=false} 时前端要<b>隐藏 / 置灰技能 UI</b>：
 * 说明沙箱那边还没配好技能能力，硬给一个空列表只会让用户以为「技能被清空了」。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class SkillListVO {

    /**
     * 技能清单
     */
    private List<SkillInfoVO> skills;

    /**
     * 技能能力现在可用吗
     */
    private Boolean skillsAvailable;
}
