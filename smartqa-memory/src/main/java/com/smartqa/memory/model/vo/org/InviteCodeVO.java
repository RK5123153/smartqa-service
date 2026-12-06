package com.smartqa.memory.model.vo.org;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 邀请码 —— 出参(D-15)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InviteCodeVO {

    /**
     * 邀请码
     */
    private String inviteCode;
}
