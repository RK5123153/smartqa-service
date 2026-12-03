package com.smartqa.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * RocketMQ 配置 —— <b>跨服务契约</b>。
 *
 * <p>⚠️ <b>为什么不用 spring-boot-starter-rocketmq</b>:那个 starter 还停在
 * Spring Boot 2.x/3.x 时代,在 Boot 4 上自动配置会挂。本项目直接用官方
 * {@code rocketmq-client} 自己封装几个 Bean —— 一百来行,全部可控。
 *
 * <p>⚠️ <b>「哪些消息」是契约,「怎么发」不是</b>:主题名、标签、消息体结构
 * 属于跨服务约定,写在这份配置里,生产者消费者都从这儿取 —— 改主题名只改一处。
 */
@Data
@Component
@ConfigurationProperties(prefix = "app.rocketmq")
public class RocketMqProperties {

    /** NameServer 地址 */
    private String nameServer = "127.0.0.1:9876";

    /** 生产者组 */
    private String producerGroup = "smartqa-producer";

    /** 消费者组 */
    private String consumerGroup = "smartqa-consumer";

    /** 主题(知识入库这一类异步任务) */
    private String topic = "smartqa-knowledge-md-ready";

    /** 标签(同一个主题下区分业务) */
    private String tag = "md-ready";

    /** 发送超时(毫秒) */
    private int sendTimeout = 3000;

    /** 消费线程数(不能小于 RocketMQ 的 min 默认值 20) */
    private int consumeThreadMax = 20;

    /** 是否启用消息队列 */
    private boolean enabled = false;
}
