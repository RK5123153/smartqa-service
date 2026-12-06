package com.smartqa.auth.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 密码哈希器 —— BCrypt(自带盐,同一个密码每次哈希都不一样,彩虹表直接失效)。
 *
 * <p>⚠️ 只引 {@code spring-security-crypto}:不要 spring-security-config / web,
 * 那套过滤器链会和 common 里的 {@code JwtAuthFilter} 各干各的。
 *
 * <p>⚠️ 强度用默认 10:再高登录就要等几百毫秒,而登录接口没有任何防爆破措施时,
 * 高强度等于给攻击者送 CPU 消耗。
 */
@Configuration
public class PasswordEncoderConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
