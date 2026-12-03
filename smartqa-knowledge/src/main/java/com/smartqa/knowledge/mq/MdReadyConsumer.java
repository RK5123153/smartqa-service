package com.smartqa.knowledge.mq;

import com.smartqa.common.config.RocketMqProperties;
import com.smartqa.knowledge.service.MdVectorizeService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.consumer.DefaultMQPushConsumer;
import org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyStatus;
import org.apache.rocketmq.client.consumer.listener.MessageListenerConcurrently;
import org.apache.rocketmq.common.message.MessageExt;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 「文件已就绪」消息的消费者 —— <b>知识入库的 worker</b>。
 *
 * <p>⚠️ <b>幂等靠「状态机」而不是靠「消息去重」</b>:同一个文件可能被重复投递
 * (重试、消费者重启后重投),但 {@code MdVectorizeService} 领任务时会把状态从
 * 「待处理」改成「向量化中」—— 改成功的人才处理,改失败的直接跳过。
 * 所以「至少一次投递 + 幂等消费」= 恰好一次的业务效果。
 *
 * <p>⚠️ <b>消费失败要抛异常</b>:不抛的话 RocketMQ 认为消费成功,消息就没了。
 * 抛异常 → 重试 → 重试 N 次还失败 → 进死信队列,可以人工捞出来重放。
 */
@Component
@ConditionalOnProperty(prefix = "app.knowledge", name = "role", havingValue = "worker")
@Slf4j
public class MdReadyConsumer implements MessageListenerConcurrently {

    /** 配置 */
    private final RocketMqProperties properties;

    /** 向量化服务 */
    private final MdVectorizeService vectorizeService;

    /** 消费者 */
    private final DefaultMQPushConsumer consumer;

    public MdReadyConsumer(RocketMqProperties properties, MdVectorizeService vectorizeService) {
        this.properties = properties;
        this.vectorizeService = vectorizeService;
        this.consumer = new DefaultMQPushConsumer(properties.getConsumerGroup());
        this.consumer.setNamesrvAddr(properties.getNameServer());
        // ⚠️ RocketMQ 要求 consumeThreadMin <= consumeThreadMax,而 min 的默认值是 20 ——
        //    只设 max 不设 min 的话,设成小于 20 的值启动就会报
        //    "consumeThreadMin (20) is larger than consumeThreadMax (8)"
        this.consumer.setConsumeThreadMin(Math.min(4, properties.getConsumeThreadMax()));
        this.consumer.setConsumeThreadMax(properties.getConsumeThreadMax());
        this.consumer.setConsumeMessageBatchMaxSize(1);
    }

    /**
     * 启动消费者。
     */
    @PostConstruct
    public void start() {
        try {
            consumer.subscribe(properties.getTopic(), properties.getTag());
            consumer.registerMessageListener(this);
            consumer.start();
            log.info("[mq] 消费者已启动:group={}, topic={}, tag={}",
                    properties.getConsumerGroup(), properties.getTopic(), properties.getTag());
        } catch (Exception e) {
            throw new IllegalStateException("RocketMQ 消费者启动失败:" + e.getMessage(), e);
        }
    }

    /**
     * 关闭消费者。
     */
    @PreDestroy
    public void shutdown() {
        consumer.shutdown();
    }

    @Override
    public ConsumeConcurrentlyStatus consumeMessage(List<MessageExt> msgs, org.apache.rocketmq.client.consumer.listener.ConsumeConcurrentlyContext context) {
        MessageExt ext = msgs.get(0);
        try {
            String body = new String(ext.getBody(), StandardCharsets.UTF_8);
            long mdStorageId = extractLong(body, "mdStorageId");
            String fileName = extractString(body, "fileName");
            log.info("[mq] 收到「文件已就绪」:fileId={}, file={}", mdStorageId, fileName);
            if (mdStorageId <= 0) {
                log.warn("[mq] 消息体里没有文件 ID,丢弃:{}", body);
                return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
            }
            vectorizeService.vectorizeById(mdStorageId);
            return ConsumeConcurrentlyStatus.CONSUME_SUCCESS;
        } catch (Exception e) {
            // ⚠️ 抛出去 → RocketMQ 重试;重试多次还失败 → 进死信队列
            log.error("[mq] 消费「文件已就绪」失败,交给重试:{}", e.getMessage(), e);
            return ConsumeConcurrentlyStatus.RECONSUME_LATER;
        }
    }

    /** 从 JSON 里取一个数字字段(消息体很小,手写解析比引 Jackson 划算) */
    private static long extractLong(String json, String field) {
        String key = "\"" + field + "\":";
        int i = json.indexOf(key);
        if (i < 0) {
            return -1L;
        }
        int start = i + key.length();
        int end = start;
        while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '-')) {
            end++;
        }
        try {
            return Long.parseLong(json.substring(start, end));
        } catch (RuntimeException e) {
            return -1L;
        }
    }

    /** 从 JSON 里取一个字符串字段 */
    private static String extractString(String json, String field) {
        String key = "\"" + field + "\":\"";
        int i = json.indexOf(key);
        if (i < 0) {
            return null;
        }
        int start = i + key.length();
        int end = json.indexOf('"', start);
        return end < 0 ? null : json.substring(start, end);
    }
}
