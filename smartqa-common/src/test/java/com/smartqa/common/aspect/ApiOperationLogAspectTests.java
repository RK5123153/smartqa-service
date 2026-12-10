package com.smartqa.common.aspect;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link ApiOperationLogAspect#safeToJson(Object)} 的单元测试 —— 不连库、不起 Spring 上下文。
 *
 * <p>这个方法是「接口出入参会不会把凭据写进日志」的唯一闸门,所以单独钉死:
 * <ul>
 *   <li>入参 / 出参<b>都</b>要脱敏(切面两条日志都走它);</li>
 *   <li>顺序是<b>先脱敏、再截断</b> —— 跨在 2000 字边界上的密钥不能露出半截;</li>
 *   <li>日志格式本身不变(截断标记、MultipartFile 分支、转 JSON 失败的兜底文案);</li>
 *   <li>转 JSON 失败退回 {@code toString()} 时<b>同样</b>要脱敏。</li>
 * </ul>
 */
class ApiOperationLogAspectTests {

    /**
     * 密钥形态样本 —— 原先是实测从 deploy 日志里扫出来的真 key，2026-12-10 换成等长的假串。
     *
     * <p>🔴 **不要还原成真 key**：本仓库是 public，真 key 进了版本库就等于永久公开。
     * 脱敏只认「形态」({@code sk-} + ≥16 位)，与具体字符无关 —— 假串照样覆盖同一条代码路径。
     */
    private static final String SECRET_1 = "sk-fakeAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA";
    private static final String SECRET_2 = "sk-fakeBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB";

    @Test
    @DisplayName("出参里的明文 token(签发密钥接口)→ 打码")
    void responseTokenMasked() {
        Map<String, Object> rsp = new LinkedHashMap<>();
        rsp.put("success", true);
        rsp.put("data", Map.of("id", 12L, "token", SECRET_1, "name", "我的密钥"));

        String logged = ApiOperationLogAspect.safeToJson(rsp);

        assertFalse(logged.contains(SECRET_1), "出参里的明文 token 绝不能进日志:" + logged);
        assertTrue(logged.contains("****"), logged);
        assertTrue(logged.contains("我的密钥"), "普通字段要留着排查:" + logged);
    }

    @Test
    @DisplayName("入参里的明文密码 → 打码")
    void requestPasswordMasked() {
        Map<String, Object> req = new LinkedHashMap<>();
        req.put("username", "probe");
        req.put("password", "p@ssw0rd-123");
        req.put("newPassword", "another-secret");

        String logged = ApiOperationLogAspect.safeToJson(req);

        assertFalse(logged.contains("p@ssw0rd-123"), logged);
        assertFalse(logged.contains("another-secret"), logged);
        assertTrue(logged.contains("probe"), logged);
    }

    @Test
    @DisplayName("先脱敏再截断:跨在 2000 字边界上的密钥不能露出半截")
    void redactBeforeTruncate() {
        Map<String, Object> payload = new LinkedHashMap<>();
        // 开头一把(必然落在截断窗口内)
        payload.put("a", SECRET_1);
        // 把第二把密钥顶到 2000 字边界附近
        payload.put("filler", "x".repeat(1990));
        payload.put("z", SECRET_2);

        String logged = ApiOperationLogAspect.safeToJson(payload);

        assertTrue(logged.contains("…(已截断"), "长内容仍然要截断,格式不变:" + logged);
        assertFalse(logged.contains(SECRET_1), logged);
        assertFalse(logged.contains(SECRET_2), logged);
        // 关键:截断不能切出密钥的前半截(否则照样能认出是哪一把)
        assertFalse(logged.contains(SECRET_1.substring(0, 12)), "不能露出密钥半截:" + logged);
        assertFalse(logged.contains(SECRET_2.substring(0, 12)), "不能露出密钥半截:" + logged);
        assertTrue(logged.contains("****"), logged);
    }

    @Test
    @DisplayName("值兜底:键名不敏感,值里带 sk- / JWT 也要打码")
    void valueFallbackInAspect() {
        Map<String, Object> payload = Map.of(
                "note", "顺手记一下 " + SECRET_1,
                "jwt", "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJ1XzEifQ.c2lnbmF0dXJl");

        String logged = ApiOperationLogAspect.safeToJson(payload);

        assertFalse(logged.contains(SECRET_1), logged);
        assertFalse(logged.contains("eyJhbGciOiJIUzI1NiJ9"), logged);
        assertTrue(logged.contains("****"), logged);
        assertTrue(logged.contains("顺手记一下"), logged);
    }

    @Test
    @DisplayName("转 JSON 失败退回 toString 时同样要脱敏(对象的 toString 里可能带着 token)")
    void toStringFallbackAlsoMasked() {
        String logged = ApiOperationLogAspect.safeToJson(new Unserializable("token=" + SECRET_1));

        assertTrue(logged.contains("转 JSON 失败"), logged);
        assertFalse(logged.contains(SECRET_1), "toString 兜底路径也要脱敏:" + logged);
        assertTrue(logged.contains("****"), logged);
    }

    @Test
    @DisplayName("null → \"null\"(格式不变)")
    void nullValue() {
        assertEquals("null", ApiOperationLogAspect.safeToJson(null));
    }

    @Test
    @DisplayName("MultipartFile 走单独分支(不序列化成 base64,格式不变)")
    void multipartFile() {
        MockMultipartFile file = new MockMultipartFile(
                "file", "a.md", "text/markdown", "hello".getBytes());

        String logged = ApiOperationLogAspect.safeToJson(file);

        assertTrue(logged.startsWith("MultipartFile{name=file"), logged);
        assertTrue(logged.contains("originalFilename=a.md"), logged);
        assertTrue(logged.contains("size=5"), logged);
    }

    @Test
    @DisplayName("普通对象原样可读(脱敏不该把排查需要的信息全抹掉)")
    void plainObjectStillReadable() {
        String logged = ApiOperationLogAspect.safeToJson(Map.of("current", 1, "size", 20, "total", 137L));

        assertTrue(logged.contains("\"current\":1"), logged);
        assertTrue(logged.contains("\"size\":20"), logged);
        assertTrue(logged.contains("\"total\":137"), logged);
        assertFalse(logged.contains("****"), logged);
    }

    /** Jackson 序列化会抛异常的对象(getter 直接抛)—— 用来走「转 JSON 失败」的兜底分支 */
    private static final class Unserializable {

        private final String raw;

        private Unserializable(String raw) {
            this.raw = raw;
        }

        public String getBoom() {
            throw new IllegalStateException("序列化不了");
        }

        @Override
        public String toString() {
            return raw;
        }
    }
}
