package com.smartqa.chat;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;


/**
 * {cls} —— {desc}
 *
 * <p>⚠️ <b>scanBasePackages 必须显式写两个</b>:
 * <ul>
 *   <li>{@code com.smartqa.chat} —— 本服务的组件</li>
 *   <li>{@code com.smartqa.common} —— 公共层(日志切面、追踪过滤器、模型配置等)</li>
 * </ul>
 * 只写默认的 {@code com.smartqa.chat} 的话,公共层的 Bean 一个都扫不到
 * (它们的包在 {@code com.smartqa.common} 下,不在本服务的包前缀里)。
 *
 * <p>⚠️ <b>不要写 {@code com.smartqa}</b>:那会把依赖 jar 里其它服务的组件也扫进来,
 * 本服务就会去创建别人的 Bean(数据源、Mapper 全乱)。
 *
 * <p>⚠️ <b>@MapperScan 是 2026-12-06 契约冻结时加的</b>(api-architect 改,别各自改):
 * 本服务以前<b>没有 domain 层</b>(没有 DO、没有 Mapper),所以没写 @MapperScan。
 * 现在 chat 模块要接两个新能力 —— 产物库({@code com.smartqa.chat.artifact})
 * 和自动化({@code com.smartqa.chat.automation})—— 它们各自要建
 * {@code com.smartqa.chat.domain.dos} + {@code com.smartqa.chat.domain.mapper},
 *  Mapper 不加这句就扫不到(报错是 "NoSuchBeanDefinitionException",不是启动期就炸,
 *  很难查)。路径必须和 Mapper 接口所在包完全一致。
 */
@SpringBootApplication(scanBasePackages = {"com.smartqa.chat", "com.smartqa.common"})
@MapperScan("com.smartqa.chat.domain.mapper")
@EnableScheduling
@EnableAsync
public class ChatApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChatApplication.class, args);
    }
}
