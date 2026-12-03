package com.smartqa.knowledge;

import org.springframework.boot.SpringApplication;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;


/**
 * {cls} —— {desc}
 *
 * <p>⚠️ <b>scanBasePackages 必须显式写两个</b>:
 * <ul>
 *   <li>{@code com.smartqa.knowledge} —— 本服务的组件</li>
 *   <li>{@code com.smartqa.common} —— 公共层(日志切面、追踪过滤器、模型配置等)</li>
 * </ul>
 * 只写默认的 {@code com.smartqa.knowledge} 的话,公共层的 Bean 一个都扫不到
 * (它们的包在 {@code com.smartqa.common} 下,不在本服务的包前缀里)。
 *
 * <p>⚠️ <b>不要写 {@code com.smartqa}</b>:那会把依赖 jar 里其它服务的组件也扫进来,
 * 本服务就会去创建别人的 Bean(数据源、Mapper 全乱)。
 */
@SpringBootApplication(scanBasePackages = {"com.smartqa.knowledge", "com.smartqa.common"})
/**
 * ⚠️ <b>只扫本服务自己的 mapper 包</b>:扫宽了会把包里的<b>接口</b>也注册成 bean,
 *    Spring AI 的 PgVectorStore 自动装配就找不到「唯一的 EmbeddingModel」,启动直接失败。
 */
@MapperScan("com.smartqa.knowledge.domain.mapper")
@EnableScheduling
@EnableAsync
public class KnowledgeApplication {

    public static void main(String[] args) {
        SpringApplication.run(KnowledgeApplication.class, args);
    }
}
