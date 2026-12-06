package com.smartqa.common.auth;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 鉴权配置 —— {@code smartqa.auth.*}(公共部分写在 {@code application-common.yml},
 * 每个服务通过 {@code spring.config.import} 引入,所以**所有模块天然拿到同一份口径**)。
 *
 * <p>⚠️ <b>密钥绝不许写进配置文件</b>:只走环境变量 {@code SMARTQA_AUTH_JWT_SECRET}
 * ({@code application-common.yml} 里是 {@code ${SMARTQA_AUTH_JWT_SECRET:}},默认值是空)。
 * <ul>
 *   <li>{@code shadow} 模式 + 密钥为空 → 过滤器不解析 token(启动时打一条 WARN),业务照常;</li>
 *   <li>{@code enforced} 模式 + 密钥为空/短于 32 字符 → <b>启动直接失败</b>
 *       (见 {@link JwtTokenProvider} 的启动校验)——「以为在鉴权、其实谁都能进」比没鉴权更危险。</li>
 * </ul>
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "smartqa.auth")
public class AuthProperties {

    /** 鉴权模式:shadow(只解析不拦) / enforced(真拦)。默认 shadow —— 见 {@link AuthMode} */
    private AuthMode mode = AuthMode.SHADOW;

    /** JWT 相关 */
    private Jwt jwt = new Jwt();

    /** 登录防爆破(失败计数 + 锁定窗口)—— 由 smartqa-auth 的 LoginAttemptGuard 读 */
    private Login login = new Login();

    /**
     * enforced 模式下<b>不需要登录</b>的路径(Ant 风格)。
     *
     * <p>默认放行:登录接口本身、actuator(健康检查/指标)、服务间内部接口、Spring 的 /error。
     * ⚠️ {@code /internal/**} 由网关 403 挡在公网外,服务间调用不带用户 token —— 别把它从列表里删掉。
     */
    private List<String> permitPaths = new ArrayList<>(List.of(
            "/v1/auth/login",
            "/actuator/**",
            "/internal/**",
            "/error"));

    /**
     * 「初始密码没改」时仍然放行的路径 —— 只有这几个能改密/看自己/退出,其它一律 403。
     */
    private List<String> passwordChangePaths = new ArrayList<>(List.of(
            "/v1/auth/password",
            "/v1/auth/me",
            "/v1/auth/logout"));

    /** 是不是 enforced(真拦) */
    public boolean isEnforced() {
        return mode == AuthMode.ENFORCED;
    }

    /** 密钥配了没有(空串 = 没配) */
    public boolean hasSecret() {
        return jwt != null && jwt.getSecret() != null && !jwt.getSecret().isBlank();
    }

    /** JWT 配置 */
    @Getter
    @Setter
    public static class Jwt {

        /**
         * HS256 密钥 —— <b>只从环境变量 {@code SMARTQA_AUTH_JWT_SECRET} 来</b>,不许硬编码。
         * 至少 32 字符(HS256 要求 256 位)。
         */
        private String secret = "";

        /** token 有效期(默认 12 小时) */
        private Duration ttl = Duration.ofHours(12);

        /** 签发者 —— 解析时必须对得上,防止别的系统签的 token 被拿来用 */
        private String issuer = "smartqa";
    }

    /** 登录防爆破配置 */
    @Getter
    @Setter
    public static class Login {

        /** 窗口内最多允许失败几次(超过就锁) */
        private int maxAttempts = 5;

        /** 失败计数的统计窗口(第一次失败时给 key 设这个 TTL) */
        private Duration window = Duration.ofMinutes(15);

        /** 锁定时长(锁上之后这段时间内一律 429,不管密码对不对) */
        private Duration lockDuration = Duration.ofMinutes(15);
    }
}
