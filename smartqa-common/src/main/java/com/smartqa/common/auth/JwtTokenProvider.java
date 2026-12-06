package com.smartqa.common.auth;

import com.smartqa.common.utils.JsonUtil;
import jakarta.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * JWT(HS256)签发与校验 —— <b>手写,零新依赖</b>。
 *
 * <p>为什么不用 jjwt / nimbus:本机 Maven 仓库里根本没有这两个包(离线编译 {@code mvn -o}),
 * 引入新依赖等于把「编不过」的风险带进所有模块。HS256 本身就是
 * {@code base64url(header).base64url(payload).base64url(HMAC-SHA256)} 三段,
 * 用 JDK 自带的 {@code javax.crypto.Mac} + {@code java.util.Base64} 就够,代码量也不大。
 *
 * <p>⚠️ <b>密钥只从配置/环境变量读</b>({@code smartqa.auth.jwt.secret} ← {@code SMARTQA_AUTH_JWT_SECRET}),
 * 任何地方都不许出现硬编码密钥。
 *
 * <p>⚠️ <b>校验项一个都不能少</b>:三段结构、alg 必须是 HS256(挡住 {@code alg=none} 攻击)、
 * 签名常量时间比对、iss 对得上、exp 没过期、sub 非空。
 */
@Slf4j
@Component
public class JwtTokenProvider {

    /** 签名算法 */
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    /** 唯一的 alg —— 解析时看到别的(尤其是 "none")直接拒 */
    private static final String ALG = "HS256";

    /** HS256 要求密钥至少 256 位 = 32 字节 */
    private static final int MIN_SECRET_LENGTH = 32;

    private final AuthProperties properties;

    public JwtTokenProvider(AuthProperties properties) {
        this.properties = properties;
    }

    /**
     * 启动期校验 —— enforced 模式下密钥没配好就<b>直接启动失败</b>。
     *
     * <p>理由:enforced 模式下如果密钥是空的,过滤器会「谁都不拦」,线上看起来一切正常,
     * 实际上任何人都能调所有接口 —— 比明说「没鉴权」危险得多。
     * shadow 模式则只打一条 WARN(shadow 本来就是不拦,缺密钥只是解析不了 token)。
     */
    @PostConstruct
    public void validateOnStartup() {
        if (!properties.hasSecret()) {
            if (properties.isEnforced()) {
                throw new IllegalStateException(
                        "smartqa.auth.mode=enforced 但 smartqa.auth.jwt.secret 没配"
                                + "(环境变量 SMARTQA_AUTH_JWT_SECRET)—— 拒绝以「假鉴权」启动");
            }
            log.warn("[auth] 没配 smartqa.auth.jwt.secret:token 不会被解析,当前模式={}(不拦请求)",
                    properties.getMode());
            return;
        }
        if (secretBytes().length < MIN_SECRET_LENGTH) {
            String message = "smartqa.auth.jwt.secret 短于 " + MIN_SECRET_LENGTH
                    + " 字符 —— HS256 要求密钥至少 256 位";
            if (properties.isEnforced()) {
                throw new IllegalStateException(message);
            }
            log.warn("[auth] {};当前模式={},token 不会被解析", message, properties.getMode());
            return;
        }
        log.info("[auth] 鉴权模式={},token 有效期={}", properties.getMode(), properties.getJwt().getTtl());
    }

    /** 密钥可用吗(配了且够长)—— 不可用时过滤器不解析 token */
    public boolean isEnabled() {
        return properties.hasSecret() && secretBytes().length >= MIN_SECRET_LENGTH;
    }

    /**
     * 签一个 token。
     *
     * @param userId             用户 ID(写进 {@code sub})
     * @param username           登录名
     * @param displayName        展示名(可为 null)
     * @param mustChangePassword 初始密码是否还没改(写进 {@code mcp} 声明,过滤器据此拦请求)
     * @return 签好的 token + jti + 签发/过期时间
     */
    public IssuedToken issue(String userId, String username, String displayName, boolean mustChangePassword) {
        if (!isEnabled()) {
            throw new IllegalStateException("smartqa.auth.jwt.secret 没配或太短,签不了 token");
        }
        Instant now = Instant.now();
        Instant expiresAt = now.plus(properties.getJwt().getTtl());
        String jti = UUID.randomUUID().toString().replace("-", "");

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", ALG);
        header.put("typ", "JWT");

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("iss", properties.getJwt().getIssuer());
        payload.put("sub", userId);
        payload.put("username", username);
        payload.put("display_name", displayName);
        payload.put("jti", jti);
        payload.put("iat", now.getEpochSecond());
        payload.put("exp", expiresAt.getEpochSecond());
        payload.put("mcp", mustChangePassword);

        String signingInput = encode(JsonUtil.toJsonString(header)) + "." + encode(JsonUtil.toJsonString(payload));
        String token = signingInput + "." + encode(hmacSha256(signingInput));
        return new IssuedToken(token, jti, now, expiresAt);
    }

    /**
     * 解析并校验 token —— <b>任何一项不过都返回 empty</b>(调用方决定拦不拦:shadow 放行,enforced 401)。
     *
     * <p>失败原因只进 debug 日志,不给客户端(免得把「签名对不上」这类细节白送给攻击者)。
     */
    public Optional<AuthPrincipal> parse(String token) {
        if (!isEnabled() || token == null || token.isBlank()) {
            return Optional.empty();
        }
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) {
                log.debug("[auth] token 不是三段结构");
                return Optional.empty();
            }

            // ① 签名:常量时间比对,免得被逐字节试探出来
            byte[] expected = hmacSha256(parts[0] + "." + parts[1]);
            byte[] actual = Base64.getUrlDecoder().decode(parts[2]);
            if (!MessageDigest.isEqual(expected, actual)) {
                log.debug("[auth] token 签名对不上");
                return Optional.empty();
            }

            // ② alg 必须是 HS256 —— 挡住 alg=none / 算法混淆
            Map<String, Object> header = JsonUtil.parseMap(decode(parts[0]), String.class, Object.class);
            if (header == null || !ALG.equals(header.get("alg"))) {
                log.debug("[auth] token 的 alg 不是 {}", ALG);
                return Optional.empty();
            }

            Map<String, Object> payload = JsonUtil.parseMap(decode(parts[1]), String.class, Object.class);
            if (payload == null) {
                return Optional.empty();
            }

            // ③ 签发者
            if (!properties.getJwt().getIssuer().equals(text(payload.get("iss")))) {
                log.debug("[auth] token 的 iss 不是 {}", properties.getJwt().getIssuer());
                return Optional.empty();
            }

            // ④ 过期时间
            long exp = number(payload.get("exp"));
            if (exp <= 0 || Instant.now().getEpochSecond() >= exp) {
                log.debug("[auth] token 已过期");
                return Optional.empty();
            }

            // ⑤ 主体
            String userId = text(payload.get("sub"));
            if (userId == null || userId.isBlank()) {
                log.debug("[auth] token 没有 sub");
                return Optional.empty();
            }

            long iat = number(payload.get("iat"));
            return Optional.of(new AuthPrincipal(
                    userId,
                    text(payload.get("username")),
                    text(payload.get("display_name")),
                    text(payload.get("jti")),
                    Instant.ofEpochSecond(iat > 0 ? iat : Instant.now().getEpochSecond()),
                    Instant.ofEpochSecond(exp),
                    Boolean.TRUE.equals(payload.get("mcp"))));
        } catch (RuntimeException e) {
            // Base64 解不开 / JSON 解析不了 / 字段类型不对 —— 一律当无效 token
            log.debug("[auth] token 解析失败: {}", e.getMessage());
            return Optional.empty();
        }
    }

    private byte[] hmacSha256(String signingInput) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secretBytes(), HMAC_ALGORITHM));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            // 密钥长度不合法等 —— 属配置错误,不该被当成「token 无效」吞掉
            throw new IllegalStateException("HS256 签名失败:" + e.getMessage(), e);
        }
    }

    private byte[] secretBytes() {
        String secret = properties.getJwt().getSecret();
        return secret == null ? new byte[0] : secret.getBytes(StandardCharsets.UTF_8);
    }

    private static String encode(String raw) {
        return encode(raw.getBytes(StandardCharsets.UTF_8));
    }

    private static String encode(byte[] raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    private static String decode(String encoded) {
        return new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static long number(Object value) {
        if (value instanceof Number n) {
            return n.longValue();
        }
        if (value instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException e) {
                return 0L;
            }
        }
        return 0L;
    }

    /**
     * 签发结果。
     *
     * @param token     完整的 JWT
     * @param jti       token 唯一 ID(登出时按它吊销)
     * @param issuedAt  签发时间
     * @param expiresAt 过期时间
     */
    public record IssuedToken(String token, String jti, Instant issuedAt, Instant expiresAt) {
    }
}
