package com.smartqa.auth;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * smartqa-auth —— 登录 / 当前用户 / 登出 / 改密。
 *
 * <p>⚠️ <b>scanBasePackages 必须显式写两个</b>:
 * <ul>
 *   <li>{@code com.smartqa.auth} —— 本服务的组件</li>
 *   <li>{@code com.smartqa.common} —— 公共层(鉴权过滤器、日志切面、追踪过滤器等)</li>
 * </ul>
 * 只写默认包的话,公共层的 Bean 一个都扫不到。
 *
 * <p>⚠️ <b>不要写 {@code com.smartqa}</b>:那会把依赖 jar 里其它服务的组件也扫进来。
 */
@SpringBootApplication(scanBasePackages = {"com.smartqa.auth", "com.smartqa.common"})
/** ⚠️ 只扫本服务自己的 mapper 包(扫宽了会把接口也注册成 bean) */
@MapperScan("com.smartqa.auth.domain.mapper")
public class AuthApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
    }
}
