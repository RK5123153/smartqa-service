package com.smartqa.retrieval.config;

import java.io.IOException;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * retrieval 服务自己那份 {@code application.yml} 的结构守卫。
 *
 * <p>⚠️ <b>为什么 ES 连接配置要单独守</b>:它是这一层的「缩进写错一级是静默的」的经典案例 ——
 * 共享配置({@code application-common.yml})和本服务配置({@code application.yml})是两份文件,
 * 合并的时候很容易把 {@code spring.elasticsearch} 挂错父节点(比如挂到 {@code spring.ai} 下面),
 * 而 YAML 不会报错,只会在运行期表现成「ES 连不上」。
 *
 * <p>⚠️ <b>ES 连接配置只在 retrieval 服务里</b>:别的服务不连 ES,
 * 配置跟着服务走 —— 别为了「统一」把所有中间件的配置都塞进公共文件。
 */
class RetrievalConfigTests {

    /** 公共配置(common 模块的 jar 里) */
    private static PropertySource<?> commonYaml() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application-common.yml", new ClassPathResource("application-common.yml"));
        assertFalse(sources.isEmpty(), "application-common.yml 应该能加载出属性源");
        return sources.get(0);
    }

    /** 本服务的配置 */
    private static PropertySource<?> yaml() throws IOException {
        List<PropertySource<?>> sources = new YamlPropertySourceLoader()
                .load("application.yml", new ClassPathResource("application.yml"));
        assertFalse(sources.isEmpty(), "application.yml 应该能加载出属性源");
        return sources.get(0);
    }

    @Test
    @DisplayName("ES 连接配置挂在 spring 根下(不在 spring.ai 里面)")
    void elasticsearchConfigIsAtRoot() throws IOException {
        PropertySource<?> yaml = yaml();

        String uris = (String) yaml.getProperty("spring.elasticsearch.uris");
        assertNotNull(uris, "ES 地址应该在 spring.elasticsearch.uris");
        assertTrue(uris.contains("http://192.168.100.101:9200"),
                "ES 地址的默认值应该是虚拟机上的那个,实际 " + uris);
        assertNotNull(yaml.getProperty("spring.elasticsearch.connection-timeout"), "连接超时要配");
        assertNotNull(yaml.getProperty("spring.elasticsearch.socket-timeout"), "读写超时要配");
    }

    @Test
    @DisplayName("ES 业务配置挂在 app.customer-service 下面(在公共配置里)")
    void esBusinessConfigIsUnderCustomerService() throws IOException {
        // ⚠️ 业务配置在**公共配置**里(common 的 jar 里),连接配置才在本服务
        PropertySource<?> yaml = commonYaml();

        assertNotNull(yaml.getProperty("app.customer-service.elasticsearch.enabled"), "总开关");
        assertNotNull(yaml.getProperty("app.customer-service.elasticsearch.index-name"), "索引名");
        assertNotNull(yaml.getProperty("app.customer-service.elasticsearch.recall-enabled"), "召回开关");
        assertNotNull(yaml.getProperty("app.customer-service.elasticsearch.min-score"), "绝对分数门槛");
        assertNotNull(yaml.getProperty("app.customer-service.elasticsearch.score-ratio"), "相对分数门槛");
    }
}
