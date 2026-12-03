package com.smartqa.knowledge.mq;

import com.smartqa.common.config.RocketMqProperties;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.client.producer.DefaultMQProducer;
import org.apache.rocketmq.client.producer.SendResult;
import org.apache.rocketmq.client.producer.SendStatus;
import org.apache.rocketmq.common.message.Message;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

/**
 * 「文件已就绪」消息的生产者 —— <b>知识入库的异步入口</b>。
 *
 * <p>⚠️ <b>为什么发消息而不是直接向量化</b>:
 * <ul>
 *   <li>向量化要几十秒(调 embedding 接口),放在上传接口的线程里 = 用户干等;</li>
 *   <li>直接 @Async 的话,进程一重启,排队中的任务就没了 —— 消息不会丢,
 *       重启后消费者接着干;</li>
 *   <li>消息自带重试和死信:某个文件处理失败,重试 N 次还不行就进死信队列,
 *       可以人工捞出来重放。</li>
 * </ul>
 *
 * <p>⚠️ <b>发消息失败不能影响上传</b>:文件已经落库了,用户等的是「上传成功」,
 * 不是「向量化成功」。发消息失败就记一条 ERROR —— 兜底轮询还会把这件事捡起来。
 */
@Component
@ConditionalOnProperty(prefix = "app.knowledge", name = "role", havingValue = "api", matchIfMissing = true)
@Slf4j
public class MdReadyProducer {

    /** 配置 */
    private final RocketMqProperties properties;

    /** RocketMQ 生产者 */
    private final DefaultMQProducer producer;

    public MdReadyProducer(RocketMqProperties properties) {
        this.properties = properties;
        this.producer = new DefaultMQProducer(properties.getProducerGroup());
        this.producer.setNamesrvAddr(properties.getNameServer());
        this.producer.setSendMsgTimeout(properties.getSendTimeout());
    }

    /**
     * 启动生产者。
     */
    @PostConstruct
    public void start() {
        try {
            producer.start();
            log.info("[mq] 生产者已启动:group={}, nameServer={}",
                    properties.getProducerGroup(), properties.getNameServer());
        } catch (Exception e) {
            // ⚠️ 不致命:MQ 连不上时,兜底轮询会把「待处理」的文件捡起来做向量化。
            //    直接让服务起不来反而更糟 —— 上传功能本身跟 MQ 无关。
            log.error("[mq] 生产者启动失败(兜底轮询会兜住): {}", e.getMessage());
        }
    }

    /**
     * 关闭生产者。
     */
    @PreDestroy
    public void shutdown() {
        producer.shutdown();
    }

    /**
     * 发一条「文件已就绪」。
     *
     * @param message 消息体
     * @return 是否发送成功
     */
    public boolean send(MdReadyMessage message) {
        try {
            Message msg = new Message(properties.getTopic(), properties.getTag(),
                    ("{\"mdStorageId\":" + message.mdStorageId()
                            + ",\"kbId\":" + (message.kbId() == null ? "null" : message.kbId())
                            + ",\"fileName\":\"" + (message.fileName() == null ? "" : message.fileName())
                            + "\"}").getBytes(StandardCharsets.UTF_8));
            SendResult result = producer.send(msg);
            boolean ok = result.getSendStatus() == SendStatus.SEND_OK;
            if (!ok) {
                log.warn("[mq] 发送状态不是 SEND_OK:{}", result.getSendStatus());
            }
            return ok;
        } catch (Exception e) {
            // ⚠️ 发消息失败不影响上传 —— 兜底轮询会把它捡起来
            log.error("[mq] 发送「文件已就绪」失败(fileId={}): {}", message.mdStorageId(), e.getMessage());
            return false;
        }
    }
}
