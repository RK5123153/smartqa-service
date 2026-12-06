package com.smartqa.catalog.agent.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * 智能体能力的 Mapper 扫描配置。
 *
 * <p>⚠️ {@code CatalogApplication} 的 {@code @MapperScan} 只扫 {@code com.smartqa.catalog.domain.mapper},
 * 智能体的 Mapper 在 {@code com.smartqa.catalog.agent.domain.mapper} 下 —— 不显式扫,Mapper 不会注册成 Bean,
 * Service 注入直接 {@code NoSuchBeanDefinitionException},服务起不来。
 */
@Configuration
@MapperScan("com.smartqa.catalog.agent.domain.mapper")
public class AgentMybatisConfig {
}
