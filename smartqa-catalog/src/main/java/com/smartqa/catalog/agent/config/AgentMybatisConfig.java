package com.smartqa.catalog.agent.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * 智能体能力的 Mapper 扫描配置。
 *
 * <p>⚠️ <b>为什么需要它</b>:{@code CatalogApplication} 上的
 * {@code @MapperScan("com.smartqa.catalog.domain.mapper")} 只扫既有那一包;
 * 智能体的 Mapper 在 {@code com.smartqa.catalog.agent.domain.mapper} 下,
 * 不被那一包覆盖 —— 不显式扫的话,Mapper 接口不会注册成 Bean,
 * Service 注入时直接 {@code NoSuchBeanDefinitionException},服务起不来。
 *
 * <p>⚠️ <b>为什么不改 {@code CatalogApplication}</b>:那个文件是既有文件,
 * 本轮约定「不改任何已有文件的既有逻辑」。自己加一个 {@code @Configuration} 就够了 ——
 * 多个 {@code @MapperScan} 各扫各的包,互不重叠。
 *
 * <p>（同模块的另一个实现者 toolbox 也用了同样的办法,各扫各的包。）
 */
@Configuration
@MapperScan("com.smartqa.catalog.agent.domain.mapper")
public class AgentMybatisConfig {
}
