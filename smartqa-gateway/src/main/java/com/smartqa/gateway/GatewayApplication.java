package com.smartqa.gateway;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * 网关 —— <b>唯一对外入口</b>。
 *
 * <p>⚠️ <b>它是 WebFlux 应用,不是 WebMVC</b>:Spring Cloud Gateway 5.x 基于 Reactor Netty,
 * 依赖 {@code spring-boot-starter-gateway-server-webflux}。
 * 所以这个模块<b>不依赖 smartqa-common</b> ——
 * common 里带着 spring-boot-starter-webmvc,一旦引进来,
 * 这个进程就变成 Servlet 应用,网关直接不工作(启动就报 "Netty started on port..." 之类的怪错)。
 *
 * <p>⚠️ <b>不 scanBasePackages = "com.smartqa" 那套</b>:网关不装业务组件,
 * 它只做路由。正文、提示词、检索那些都在各自服务里。
 */
@SpringBootApplication
@EnableDiscoveryClient
public class GatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(GatewayApplication.class, args);
    }
}
