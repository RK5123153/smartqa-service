package com.smartqa.memory.org.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;

/**
 * 凭据生成工具 —— <b>高熵随机 + 只存哈希</b>。
 *
 * <p>🔴 <b>安全底线</b>:
 * <ul>
 *   <li>随机源用 {@link SecureRandom},不用 {@code Random}(后者是可预测的 LCG);</li>
 *   <li>API 密钥的熵 <b>≥ 32 字节</b>(256 位),Base64URL 编码(URL 安全、可放进 header);</li>
 *   <li>存进库的是 <b>SHA-256 十六进制</b>,不是明文 —— 校验时是「拿明文算一次哈希再比对」,
 *       不是解密(所以服务端<b>根本拿不回</b>明文,这是故意的)。</li>
 * </ul>
 */
public final class SecureTokenUtil {

    /**
     * API 密钥前缀 —— 前端一眼认出这是本系统的密钥
     */
    public static final String API_KEY_PREFIX = "sk-";

    /**
     * 随机字节数(32 字节 = 256 位熵)
     */
    private static final int KEY_BYTES = 32;

    /**
     * 邀请码长度
     */
    private static final int INVITE_CODE_LENGTH = 10;

    /**
     * 邀请码字符集(去掉 0/O/1/I/l 这些容易看错的)
     */
    private static final char[] INVITE_CODE_ALPHABET =
            "23456789ABCDEFGHJKLMNPQRSTUVWXYZ".toCharArray();

    private static final SecureRandom RANDOM = new SecureRandom();

    private SecureTokenUtil() {
    }

    /**
     * 生成一把新的 API 密钥明文 —— <b>只在签发那一次返回给调用方</b>。
     *
     * <p>格式:{@code sk-} + 43 个 Base64URL 字符(32 字节熵)。
     */
    public static String newApiKey() {
        byte[] bytes = new byte[KEY_BYTES];
        RANDOM.nextBytes(bytes);
        return API_KEY_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /**
     * 生成一个邀请码。
     */
    public static String newInviteCode() {
        StringBuilder sb = new StringBuilder(INVITE_CODE_LENGTH);
        for (int i = 0; i < INVITE_CODE_LENGTH; i++) {
            sb.append(INVITE_CODE_ALPHABET[RANDOM.nextInt(INVITE_CODE_ALPHABET.length)]);
        }
        return sb.toString();
    }

    /**
     * 生成一个组织 code(唯一索引用)。
     */
    public static String newOrganizationCode(String uuid) {
        return "org_" + uuid.replace("-", "");
    }

    /**
     * SHA-256 十六进制 —— 存进 {@code key_hash} 的就是这个。
     */
    public static String sha256Hex(String plain) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(plain.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 JDK 必备算法,走不到这里
            throw new IllegalStateException("当前 JDK 不支持 SHA-256", e);
        }
    }

    /**
     * 取明文的前 8 位(存 {@code key_prefix},只用于展示)。
     */
    public static String prefixOf(String plain) {
        if (plain == null) {
            return null;
        }
        return plain.length() <= 8 ? plain : plain.substring(0, 8);
    }
}
