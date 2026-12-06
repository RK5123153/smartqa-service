package com.smartqa.chat.model.vo.automation;

import com.smartqa.chat.domain.dos.AiAutomationGrantDO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 自动化授权 —— 「这条自动化被批准可以干某件事」的凭证。
 *
 * <p>对应 WeKnora 的 {@code AutomationGrant}(契约 C-12 / C-13 / C-14)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AutomationGrantVO {

    /**
     * 授权 ID(UUID 字符串)
     */
    private String id;

    /**
     * 授权键(同一个自动化下唯一)
     */
    private String grantKey;

    /**
     * 展示名
     */
    private String label;

    /**
     * 风险档位
     */
    private String risk;

    /**
     * 关联的 prompt ID
     */
    private String promptId;

    /**
     * 创建时间(ISO-8601)
     */
    private String createTime;

    /**
     * 最后一次被使用的时间(ISO-8601)
     */
    private String lastUsedAt;

    /**
     * 过期时间(ISO-8601;null = 不过期)
     */
    private String lapse;

    /**
     * 从 DO 转成 VO。
     *
     * @param row 授权记录
     * @return VO;row 为 null 时返回 null
     */
    public static AutomationGrantVO from(AiAutomationGrantDO row) {
        if (row == null) {
            return null;
        }
        return AutomationGrantVO.builder()
                .id(row.getId())
                .grantKey(row.getGrantKey())
                .label(row.getLabel())
                .risk(row.getRisk())
                .promptId(row.getPromptId())
                .createTime(row.getCreateTime() == null ? null : row.getCreateTime().toString())
                .lastUsedAt(row.getLastUsedAt() == null ? null : row.getLastUsedAt().toString())
                .lapse(row.getLapse() == null ? null : row.getLapse().toString())
                .build();
    }

    /**
     * 批量转换(授权列表用)。
     *
     * @param rows 授权记录列表
     * @return VO 列表
     */
    public static List<AutomationGrantVO> from(List<AiAutomationGrantDO> rows) {
        if (rows == null) {
            return List.of();
        }
        return rows.stream().map(AutomationGrantVO::from).toList();
    }
}
