package com.smartqa.knowledge.event.listener;

import com.smartqa.common.config.TaskExecutorConfig;
import com.smartqa.knowledge.event.AiCustomerServiceMdReadyEvent;
import com.smartqa.knowledge.mq.MdReadyMessage;
import com.smartqa.knowledge.mq.MdReadyProducer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 「知识库文件已就绪」事件的订阅者 —— 收到就去切分 + 向量化。
 *
 * <p>⚠️ <b>这里只做一件事:把事件转交给 {@link MdVectorizeService}</b>。
 * 切块、调 embedding、写向量那一整套都在 service 里 —— 「文件就绪之后要干什么」
 * 以后要改,改 service 就行,不用动事件和发布方。
 *
 * <p>⚠️ <b>用 {@code @TransactionalEventListener(AFTER_COMMIT)} 而不是裸的 {@code @EventListener}</b>:
 * 裸的监听器在<b>发布事件的那一刻</b>就触发,而事件里带的是「刚落库的文件」——
 * 万一发布方在同一个事务里(比如以后给上传方法加了 {@code @Transactional}),
 * 监听器可能比事务提交更早跑,读库时那一行还没提交、根本看不见。
 * {@code AFTER_COMMIT} 保证「事务提交完了再处理」;
 * {@code fallbackExecution = true} 则照顾当前这种「没有事务」的情况 ——
 * 没事务时事件照常触发,不然这个事件会被直接丢掉,文件只能干等轮询。
 *
 * <p>⚠️ <b>{@code @Async} 指定线程池,不让它跑在发布方线程上</b>:
 * 向量化要调 embedding 接口(秒级到分钟级),跑在 HTTP 线程上等于让上传接口跟着卡住。
 * 池子满了就把任务丢掉(见 {@link TaskExecutorConfig} 里的拒绝策略),
 * 文件在库里还是「待处理」,轮询线程下一轮自然会把它领走 —— 事件只是快车道,不是唯一通路。
 */
/**
 * ⚠️ <b>只在 api 角色存在</b>:发消息是「上传那边」的活,
 * worker 角色是「消费消息」的活,两边职责正好相反。
 */
@ConditionalOnProperty(prefix = "app.knowledge", name = "role",
        havingValue = "api", matchIfMissing = true)
@Component
@Slf4j
public class AiCustomerServiceMdReadyListener {

    /** 消息生产者 —— 把「该干活了」这件事发到消息队列 */
    private final MdReadyProducer producer;

    public AiCustomerServiceMdReadyListener(MdReadyProducer producer) {
        this.producer = producer;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    @Async(TaskExecutorConfig.MD_VECTORIZE_EXECUTOR)
    public void onMdReady(AiCustomerServiceMdReadyEvent event) {
        log.info("[md-event] 收到就绪事件: id={}, 文件={}, 路径={}",
                event.mdStorageId(), event.originalFileName(), event.filePath());
        // ⚠️ 这里**只发消息,不干活** —— 真正的向量化由 worker 进程消费消息去做。
        //    拆成两个进程的理由:向量化要几十秒(调 embedding 接口),
        //    放在 API 进程里会占着它的线程和内存;
        //    而且 API 进程重启时,消息还在队列里,worker 接着干,活不会丢。
        // ⚠️ 知识库 ID 这里传 null:消费者只拿文件 ID 去处理,
        //    归属是「处理时从文件表里读」的,消息里不必冗余一份(省得两份数据不一致)
        producer.send(new MdReadyMessage(event.mdStorageId(), null, event.originalFileName()));
    }
}
