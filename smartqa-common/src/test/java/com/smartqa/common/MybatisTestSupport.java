package com.smartqa.common;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.smartqa.common.config.ModelCatalogProperties;
import javax.sql.DataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.session.defaults.DefaultSqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * 测试用的 MyBatis Plus 会话工厂 —— <b>不起 Spring 上下文</b>。
 *
 * <p>为什么不用 {@code @SpringBootTest}:那会把整个应用拉起来(Cassandra 连接、MCP 客户端起 node 子进程),
 * 而本项目的单元测试约定是「不起 Spring 上下文、不连 Cassandra、不烧 token」。
 * 这里只手工搭一个 SqlSessionFactory,连的是真 PostgreSQL —— 查表名、列名映射、SQL 对不对,都能验出来。
 *
 * <p>默认走 <b>p6spy</b>(和开发环境一致),控制台会打印实际执行的 SQL + 耗时;关掉:
 * {@code -Dpostgres.p6spy=false} 或环境变量 {@code POSTGRES_P6SPY=false}。
 *
 * <p>连接参数走系统属性 / 环境变量,和 application-dev.yml 保持同一套名字:
 * {@code -Dpostgres.url=... -Dpostgres.username=... -Dpostgres.password=...}
 * 或环境变量 {@code POSTGRES_URL / POSTGRES_USERNAME / POSTGRES_PASSWORD}。
 *
 * <p>🔴 <b>默认不连库,必须显式指定</b> —— {@code postgres.url} 没传就直接抛异常。
 * <ul>
 *   <li>历史上这里默认连 {@code robot} 库,而本轮 DDL 全在 {@code pg_*} 库 → 测试报
 *       「relation does not exist」,看起来像代码缺陷,其实是连错库;更糟的是它让人以为「测试跑过了」。</li>
 *   <li>也不能把默认指向某个真实开发库:那会让测试**写脏真实数据**。</li>
 * </ul>
 * 各模块该连哪个库:
 * <pre>
 *   catalog / media            → pg_catalog
 *   chat / memory / auth       → pg_chat
 *   knowledge                  → pg_knowledge
 *   retrieval                  → pg_retrieval
 * </pre>
 * 例:{@code mvn -o test -pl smartqa-catalog -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/pg_catalog}
 * <p>⚠️ 一次 reactor run 只能带一个 {@code -Dpostgres.url}:多模块共用一个库会产生「表不存在」的假失败,
 * 要按模块分开跑。
 */
public final class MybatisTestSupport {

    private static final String DEFAULT_USER = "postgres";
    private static final String DEFAULT_PASSWORD = "postgres";

    private static final boolean P6SPY_ENABLED = !"false".equalsIgnoreCase(
            prop("postgres.p6spy", "true"));

    private MybatisTestSupport() {
    }

    public static DataSource dataSource() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        String url = prop("postgres.url", null);
        if (url == null) {
            throw new IllegalStateException("""
                    没有指定测试要连哪个库 —— 故意不设默认库(默认指向 robot 会连错库、默认指向真实库会写脏数据)。

                    请显式传:  -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/<库名>
                    或环境变量:POSTGRES_URL=jdbc:postgresql://192.168.100.101:5432/<库名>

                    各模块该连哪个库:
                      catalog / media      → pg_catalog
                      chat / memory / auth → pg_chat
                      knowledge            → pg_knowledge
                      retrieval            → pg_retrieval

                    例:mvn -o test -pl smartqa-catalog -Dpostgres.url=jdbc:postgresql://192.168.100.101:5432/pg_catalog
                    """);
        }
        if (P6SPY_ENABLED) {
            // ⚠️ spy.properties 里 deregisterdrivers=true,会把真实的 pg 驱动从 DriverManager 里摘掉;
            //    而 DriverManagerDataSource 走的是 DriverManager.getConnection ——
            //    所以 URL 必须带 jdbc:p6spy: 前缀,否则报 "No suitable driver"。
            ds.setDriverClassName("com.p6spy.engine.spy.P6SpyDriver");
            ds.setUrl(withSpyPrefix(url));
        } else {
            ds.setDriverClassName("org.postgresql.Driver");
            ds.setUrl(url);
        }
        ds.setUsername(prop("postgres.username", DEFAULT_USER));
        ds.setPassword(prop("postgres.password", DEFAULT_PASSWORD));
        return ds;
    }

    private static String withSpyPrefix(String url) {
        if (url.startsWith("jdbc:p6spy:")) {
            return url;
        }
        String real = url.startsWith("jdbc:") ? url.substring("jdbc:".length()) : url;
        return "jdbc:p6spy:" + real;
    }

    /**
     * 会话工厂 —— 注册各个 Mapper 接口。
     *
     * <p>{@code mapUnderscoreToCamelCase} 打开:Java 字段驼峰 ↔ 数据库列下划线(chatUuid ↔ chat_uuid)。
     */
    public static SqlSessionFactory sessionFactory(Class<?>... mappers) throws Exception {
        MybatisSqlSessionFactoryBean bean = new MybatisSqlSessionFactoryBean();
        bean.setDataSource(dataSource());
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        addMappers(configuration, mappers);
        bean.setConfiguration(configuration);
        return bean.getObject();
    }

    /**
     * 一个<b>会话自己管事务</b>的会话工厂 —— {@code commit()} / {@code rollback()} 真的会生效。
     *
     * <p>⚠️ <b>为什么需要它</b>:默认那个工厂({@link #sessionFactory()})的事务工厂是 Spring 的
     * {@code SpringManagedTransactionFactory} —— <b>提交/回滚都归 Spring 管,它自己一个都不碰</b>,
     * 连接一直是 {@code autoCommit=true}:在默认工厂开的会话里,每条语句当场就提交了,
     * <b>压根没有「回滚」这回事</b>。
     * <p>要测「事务回滚之后数据还在不在」(比如「失败标记会不会被外层回滚带走」),
     * 就得用这个工厂:{@code JdbcTransactionFactory} 会真的把 {@code commit}/{@code rollback}
     * 落到连接上。
     */
    public static SqlSessionFactory transactionalSessionFactory(Class<?>... mappers) throws Exception {
        Environment environment = new Environment("transactional", new JdbcTransactionFactory(), dataSource());
        MybatisConfiguration configuration = new MybatisConfiguration(environment);
        configuration.setMapUnderscoreToCamelCase(true);
        addMappers(configuration, mappers);
        return new DefaultSqlSessionFactory(configuration);
    }

    /**
     * 注册 Mapper 接口 —— <b>由调用方指定</b>。
     *
     * <p>⚠️ <b>为什么不写死</b>:这个辅助类在 common 模块里(给所有服务共用),
     * 而各服务的 Mapper 属于各服务自己的模块 —— common 依赖它们会形成 Maven 循环依赖。
     * 所以「注册哪几个 Mapper」交给调用方决定。
     */
    private static void addMappers(MybatisConfiguration configuration, Class<?>... mappers) {
        for (Class<?> mapper : mappers) {
            configuration.addMapper(mapper);
        }
    }

    private static String prop(String key, String fallback) {
        String value = System.getProperty(key);
        if (value != null && !value.isBlank()) {
            return value;
        }
        value = System.getenv(key.replace('.', '_').toUpperCase());
        return (value == null || value.isBlank()) ? fallback : value;
    }

    /**
     * 一份最小可用的模型配置(和 application-models.yml 的默认值对齐)——
     * 给 {@code ChatSessionService} 用:新建会话时要拿默认模型名填 {@code t_chat.model}。
     */
    public static ModelCatalogProperties catalog() {
        ModelCatalogProperties catalog = new ModelCatalogProperties();
        catalog.setDefaultProvider("minimax");
        ModelCatalogProperties.ProviderConfig cfg = new ModelCatalogProperties.ProviderConfig();
        cfg.setDefaultModel("MiniMax-M3");
        catalog.getModels().put("minimax", cfg);
        return catalog;
    }
}
