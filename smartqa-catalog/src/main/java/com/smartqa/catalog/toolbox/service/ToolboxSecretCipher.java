package com.smartqa.catalog.toolbox.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 凭据的加密 / 掩码 —— 工具箱的「保险箱」底层。
 *
 * <p><b>两条铁律</b>：
 * <ol>
 *   <li>明文<b>不落库</b> —— 落库的是 AES-GCM 密文（{@code v1:<iv>:<ciphertext>}）；</li>
 *   <li>明文<b>不回显</b> —— 对外只给掩码（{@code sk-a****yz}）。</li>
 * </ol>
 *
 * <p>⚠️ <b>密钥从哪来</b>：优先 {@code app.toolbox.credential-key}（或环境变量
 * {@code SMARTQA_TOOLBOX_CREDENTIAL_KEY}）；没配就退到一个<b>开发默认值</b>并打 WARN ——
 * 开发机方便，但生产必须显式配一把自己的密钥，否则不同环境的密文互不通用。
 */
@Component
public class ToolboxSecretCipher {

    private static final Logger log = LoggerFactory.getLogger(ToolboxSecretCipher.class);

    /**
     * 密文版本前缀（以后换算法时靠它区分）
     */
    private static final String VERSION = "v1";

    /**
     * GCM 推荐的 IV 长度（12 字节）
     */
    private static final int IV_LENGTH = 12;

    /**
     * GCM 认证标签长度（位）
     */
    private static final int TAG_LENGTH_BITS = 128;

    /**
     * 开发环境兜底密钥 —— ⚠️ 生产必须用 app.toolbox.credential-key 覆盖
     */
    private static final String DEV_FALLBACK_KEY = "smartqa-toolbox-dev-fallback-key";

    /**
     * 「看起来像密钥」的键名 —— headers / env_vars 里的这些键值会被挪进凭据表。
     *
     * <p>⚠️ 这是<b>启发式</b>判断，不是万无一失：叫 {@code X-Custom} 的头里也可能塞着密钥。
     * 但漏判的后果（明文落库）比误判的后果（多存一条凭据）严重得多，所以宁可多挪。
     */
    private static final Pattern SECRET_KEY_PATTERN =
            Pattern.compile(".*(key|token|secret|password|passwd|pwd|credential|auth|sign).*",
                    Pattern.CASE_INSENSITIVE);

    private final SecretKeySpec key;

    private final SecureRandom random = new SecureRandom();

    /**
     * @param configuredKey 配的密钥（为空就用开发兜底值）
     */
    public ToolboxSecretCipher(@Value("${app.toolbox.credential-key:}") String configuredKey) {
        String material = (configuredKey == null || configuredKey.isBlank()) ? DEV_FALLBACK_KEY : configuredKey;
        if (material.equals(DEV_FALLBACK_KEY)) {
            log.warn("[toolbox-cipher] ⚠️ 没配 app.toolbox.credential-key,用的是开发兜底密钥 —— "
                    + "生产环境必须显式配置（不同环境的密文不通用）");
        }
        this.key = new SecretKeySpec(sha256(material), "AES");
    }

    /**
     * 掩码 —— 让人认出「配的是哪一把」，但看不出是哪一把。
     *
     * @param plain 明文
     * @return 形如 {@code sk-a****yz} 的掩码；入参为空返回 null
     */
    public static String mask(String plain) {
        if (plain == null || plain.isEmpty()) {
            return null;
        }
        int len = plain.length();
        if (len <= 8) {
            return "****";
        }
        return plain.substring(0, 3) + "****" + plain.substring(len - 3);
    }

    /**
     * 这个键名看起来像不像一个秘密。
     *
     * @param key 键名
     * @return 像 → true
     */
    public static boolean isSecretKey(String key) {
        if (key == null || key.isBlank()) {
            return false;
        }
        return SECRET_KEY_PATTERN.matcher(key.toUpperCase(Locale.ROOT)).matches();
    }

    /**
     * SHA-256 —— 把任意长度的密钥材料压成 32 字节（AES-256 的 key 长度）
     */
    private static byte[] sha256(String material) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(material.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用:" + e.getMessage(), e);
        }
    }

    /**
     * 加密 —— 明文进去，密文出来。
     *
     * @param plain 明文（null / 空 → 返回 null，不存这一条）
     * @return {@code v1:<base64(iv)>:<base64(ciphertext+tag)>}
     */
    public String encrypt(String plain) {
        if (plain == null || plain.isEmpty()) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            byte[] encrypted = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            return VERSION + ":" + Base64.getEncoder().encodeToString(iv) + ":"
                    + Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new IllegalStateException("凭据加密失败:" + e.getMessage(), e);
        }
    }

    /**
     * 解密 —— 密文进，明文出。
     *
     * <p>⚠️ <b>只给服务端内部用</b>（比如探测时拼认证头），<b>不许</b>出现在任何响应里。
     *
     * @param cipherText 密文
     * @return 明文；解不开返回 null
     */
    public String decrypt(String cipherText) {
        if (cipherText == null || cipherText.isBlank()) {
            return null;
        }
        try {
            String[] parts = cipherText.split(":");
            if (parts.length != 3 || !VERSION.equals(parts[0])) {
                return null;
            }
            byte[] iv = Base64.getDecoder().decode(parts[1]);
            byte[] encrypted = Base64.getDecoder().decode(parts[2]);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
        } catch (Exception e) {
            // 解不开（换了密钥 / 数据坏了）—— 当成「没配」，别把异常抛给调用方
            log.warn("[toolbox-cipher] 密文解密失败（密钥变了？数据坏了？): {}", e.getMessage());
            return null;
        }
    }
}
