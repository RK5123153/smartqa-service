package com.smartqa.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * 密码哈希兼容性 —— 钉死「种子脚本(python bcrypt)写进去的哈希,登录侧(Java BCrypt)能验过」。
 *
 * <p>⚠️ 这条是**跨语言边界**,不测就等着线上「所有人都登不进去」:
 * python 的 {@code bcrypt} 默认生成 {@code $2b$} 前缀,Spring Security 的
 * {@code BCryptPasswordEncoder} 要能认它。哈希格式、强度、编码任一处对不上,
 * 表现都是「密码明明对,却一直提示用户名或密码不正确」—— 而且日志里什么都看不出来。
 *
 * <p>fixture 由 {@code python -c "import bcrypt; print(bcrypt.hashpw(b'test-password-123', bcrypt.gensalt(rounds=10)))"}
 * 生成,与 {@code smartqa-auth/seed/seed_users.py} 用的是同一套参数(rounds=10)。
 */
class PasswordHashCompatibilityTests {

    /** python bcrypt(rounds=10)对 test-password-123 生成的哈希 */
    private static final String PYTHON_BCRYPT_HASH =
            "$2b$10$fveW2jd9WdJUweb3i5DhKuD/duf0ebf11a1pkSiQKKAE9tKQlbFO.";

    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Test
    @DisplayName("python 种子脚本写的哈希 → Java 侧能验过")
    void pythonSeedHashVerifies() {
        assertTrue(encoder.matches("test-password-123", PYTHON_BCRYPT_HASH),
                "种子脚本生成的 $2b$ 哈希必须能被 BCryptPasswordEncoder 认");
    }

    @Test
    @DisplayName("错的密码 → 验不过(哈希不是摆设)")
    void wrongPasswordRejected() {
        assertFalse(encoder.matches("wrong-password", PYTHON_BCRYPT_HASH));
        assertFalse(encoder.matches("", PYTHON_BCRYPT_HASH));
    }

    @Test
    @DisplayName("Java 侧新编码的哈希自己也认(改密链路)")
    void javaEncodedHashVerifies() {
        String hash = encoder.encode("another-password-456");

        assertTrue(encoder.matches("another-password-456", hash));
        assertFalse(encoder.matches("another-password-457", hash));
        assertTrue(hash.startsWith("$2"), "BCrypt 哈希应以 $2 开头:" + hash);
    }
}
