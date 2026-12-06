package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一个凭据字段的对外形状 —— <b>只有「配没配」和掩码，没有明文</b>。
 *
 * <p>照搬 WeKnora 的规则：任何端点都不返回密钥本身。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class CredentialFieldVO {

    /**
     * 是否已配置
     */
    private Boolean configured;

    /**
     * 掩码（形如 {@code sk-a****yz}）—— 用来让人认出「配的是哪一把」，不是密钥本身
     */
    private String masked;
}
