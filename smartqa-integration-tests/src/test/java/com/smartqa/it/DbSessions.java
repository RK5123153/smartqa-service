package com.smartqa.it;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import javax.sql.DataSource;
import org.apache.ibatis.session.SqlSessionFactory;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * <b>按库</b>建会话工厂 —— 本模块的用例横跨多个库。
 *
 * <p>⚠️ <b>为什么不能直接用 {@code MybatisTestSupport}</b>:它一次只认一个 {@code postgres.url},
 * 而本模块的用例分属不同的库(catalog 的表在 {@code pg_catalog}、memory 的表在 {@code pg_chat})。
 * 照原样跑,连 {@code pg_chat} 时 catalog 那条会报「relation "t_ai_model" does not exist」——
 * 看着像代码缺陷,其实是连错了库。
 *
 * <p>⚠️ <b>为什么不往 common 的公共方法里加</b>:那个类同时有别人在改(共享索引),
 * 在那儿改容易撞车 —— 这里自己搭一份,只服务本模块。
 *
 * <p><b>库名怎么定</b>:主机、端口、账号都跟 {@code postgres.url} 走(同一个 PG 实例),
 * 只把库名换成目标库;要指向别的实例,用 {@code postgres.url.<库名>} 整条覆盖
 * (例如 {@code -Dpostgres.url.pg_catalog=jdbc:...:5432/pg_catalog})。
 */
final class DbSessions {

    private static final String DEFAULT_USER = "postgres";
    private static final String DEFAULT_PASSWORD = "postgres";

    private DbSessions() {
    }

    /**
     * 建一个连着指定库的会话工厂。
     *
     * @param dbName  库名(例如 {@code pg_chat})
     * @param mappers 注册进去的 Mapper 接口
     */
    static SqlSessionFactory forDatabase(String dbName, Class<?>... mappers) throws Exception {
        MybatisSqlSessionFactoryBean bean = new MybatisSqlSessionFactoryBean();
        bean.setDataSource(dataSource(urlFor(dbName)));
        MybatisConfiguration configuration = new MybatisConfiguration();
        configuration.setMapUnderscoreToCamelCase(true);
        for (Class<?> mapper : mappers) {
            configuration.addMapper(mapper);
        }
        bean.setConfiguration(configuration);
        return bean.getObject();
    }

    /** 目标库的 URL:优先用 {@code postgres.url.<库名>} 覆盖,否则沿用 {@code postgres.url} 的主机账号、只换库名。 */
    private static String urlFor(String dbName) {
        String override = prop("postgres.url." + dbName, null);
        if (override != null) {
            return override;
        }
        String base = prop("postgres.url", null);
        if (base == null) {
            throw new IllegalStateException("""
                    没有指定测试要连哪个库 —— 传 -Dpostgres.url=jdbc:p6spy:postgresql://192.168.100.101:5432/pg_chat
                    (本模块横跨 pg_chat / pg_catalog,这里只拿它当主机、端口、账号的模板,库名按用例来定)
                    """);
        }
        int query = base.indexOf('?');
        String head = query < 0 ? base : base.substring(0, query);
        String tail = query < 0 ? "" : base.substring(query);
        int slash = head.lastIndexOf('/');
        String prefix = slash < 0 ? head + "/" : head.substring(0, slash + 1);
        return prefix + dbName + tail;
    }

    private static DataSource dataSource(String url) {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        if (!"false".equalsIgnoreCase(prop("postgres.p6spy", "true"))) {
            // ⚠️ spy.properties 里 deregisterdrivers=true 会把真实的 pg 驱动从 DriverManager 摘掉,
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

    private static String prop(String key, String fallback) {
        String value = System.getProperty(key);
        if (value != null && !value.isBlank()) {
            return value;
        }
        value = System.getenv(key.replace('.', '_').toUpperCase());
        return (value == null || value.isBlank()) ? fallback : value;
    }
}
