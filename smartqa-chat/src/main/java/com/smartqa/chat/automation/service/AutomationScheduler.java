package com.smartqa.chat.automation.service;

import com.smartqa.chat.domain.dos.AiAutomationDO;
import com.smartqa.chat.domain.dos.AiAutomationRunDO;
import com.smartqa.chat.domain.mapper.AiAutomationMapper;
import com.smartqa.chat.model.vo.automation.AutomationTriggerVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;

/**
 * 自动化调度器 —— <b>到点了就去跑</b>。
 *
 * <p>⚠️ <b>选型:Spring {@code @Scheduled} 轮询,不是 RocketMQ 延时消息,也不是自造调度器</b>。
 * 理由:
 * <ul>
 *   <li><b>chat 模块已经有 {@code @EnableScheduling}</b>(见 {@code ChatApplication})——
 *       零新增依赖,不用改任何共享文件;</li>
 *   <li><b>RocketMQ 的延时消息只有固定的 18 档延迟</b>(1s/5s/10s/30s/1m/2m/…/2h),
 *       表达不了「工作日 9 点」这种 cron;而且延时消息<b>取消不了</b>——
 *       用户暂停任务时,已经排好的那条消息还在队列里,到了点照样触发;</li>
 *   <li><b>「注册式」调度器(每个任务注册一个定时器)在重启后会漏</b>:
 *       启动时要把所有任务重新注册一遍,漏一条那个任务就再也不会跑;
 *       而「到期时间」存在库里,重启后<b>天然自愈</b>—— 轮询第一轮就把过期的任务捡起来。</li>
 * </ul>
 *
 * <p>⚠️ <b>轮询间隔默认 30 秒</b>:到点最多晚 30 秒跑。对「每天 9 点跑一次」这种场景完全够用;
 * 真要更准就把间隔调小(配置项 {@code app.automation.poll-interval-ms})。
 *
 * <p>⚠️ <b>不补跑错过的槽位</b>(默认策略):服务宕机期间漏掉的运行,恢复后只重新排期,
 * 不一股脑补跑 —— 补跑的话,宕机 3 小时的任务重启后会连着跑 180 次。
 * 想补跑就把任务的 {@code misfire_policy} 改成 {@code run_once}。
 */
@Component
public class AutomationScheduler {

    private static final Logger log = LoggerFactory.getLogger(AutomationScheduler.class);

    /**
     * 一轮最多处理多少个到期的任务(多了怕一轮跑太久)
     */
    private static final int BATCH_LIMIT = 50;

    /**
     * 错过多久算「misfire」(补跑/跳过)—— 正常轮询的几十秒延迟不算错过
     */
    private static final long MISFIRE_THRESHOLD_SECONDS = 300L;

    /**
     * 错过策略:补跑一次
     */
    private static final String MISFIRE_RUN_ONCE = "run_once";

    /**
     * 重叠策略:排队 —— 上一次没跑完时这一槽进队列等着,同一自动化最多排一条。
     */
    private static final String OVERLAP_QUEUE = "queue";

    private final AiAutomationMapper automationMapper;

    private final AutomationRunService runService;

    private final AutomationTriggerService triggerService;

    public AutomationScheduler(AiAutomationMapper automationMapper, AutomationRunService runService,
                               AutomationTriggerService triggerService) {
        this.automationMapper = automationMapper;
        this.runService = runService;
        this.triggerService = triggerService;
    }

    /**
     * 轮询到期的任务 —— 固定间隔跑一次。
     *
     * <p>⚠️ <b>{@code initialDelay} 是给服务留的启动缓冲</b>:
     * 刚起来的这一会儿,数据源 / 模型路由可能还没就绪,这时候就触发任务是白跑。
     */
    @Scheduled(fixedDelayString = "${app.automation.poll-interval-ms:30000}",
            initialDelayString = "${app.automation.poll-initial-delay-ms:15000}")
    public void poll() {
        try {
            Instant now = Instant.now();
            List<AiAutomationDO> due = automationMapper.selectDue(now, BATCH_LIMIT);
            if (!due.isEmpty()) {
                log.info("[automation] 有 {} 个任务到点了", due.size());
                for (AiAutomationDO automation : due) {
                    try {
                        handle(automation, now);
                    } catch (Exception e) {
                        // ⚠️ 一个任务出问题不能带倒其它的
                        log.warn("[automation] 处理任务失败 id={}: {}", automation.getId(), e.getMessage());
                    }
                }
            }
            // ⚠️ 兜底:排着队但没人占着自动化的那些运行(收工那步抛异常 / 进程重启留下的孤儿)
            int started = runService.startOrphanedQueued(BATCH_LIMIT);
            if (started > 0) {
                log.info("[automation] 兜底起跑 {} 条排队中的运行", started);
            }
        } catch (Exception e) {
            log.warn("[automation] 调度轮询出错: {}", e.getMessage());
        }
    }

    /**
     * 处理一个到期的任务。
     *
     * @param automation 到期的任务
     * @param now        当前时间
     */
    void handle(AiAutomationDO automation, Instant now) {
        Instant scheduledAt = automation.getNextRunAt();
        boolean misfire = scheduledAt.isBefore(now.minusSeconds(MISFIRE_THRESHOLD_SECONDS));
        String triggerKind = misfire ? AutomationRunService.TRIGGER_MISFIRE
                : AutomationRunService.TRIGGER_SCHEDULE;

        // ⚠️ 错过策略 skip(默认):不补跑,只重新排期
        if (misfire && !MISFIRE_RUN_ONCE.equals(automation.getMisfirePolicy())) {
            runService.markSkipped(automation, scheduledAt,
                    "服务未运行,错过了这个槽位(misfire_policy=skip)");
            reschedule(automation, now);
            return;
        }

        // ⚠️ 重叠策略:上一次还没跑完时,skip 直接跳过这一槽;
        //    queue 允许排队,但最多排一条 —— 已经有一条在等就跳过,不然队列无界增长。
        boolean live = runService.activeRun(automation.getId()) != null;
        if (live) {
            if (!OVERLAP_QUEUE.equals(automation.getOverlapPolicy())) {
                runService.markSkipped(automation, scheduledAt,
                        "上一次运行还没结束(overlap_policy=skip)");
                reschedule(automation, now);
                return;
            }
            if (runService.queuedCount(automation.getId()) > 0) {
                runService.markSkipped(automation, scheduledAt,
                        "已经有一条在排队(overlap_policy=queue 最多排一条)");
                reschedule(automation, now);
                return;
            }
        }

        // ⚠️ 先把下次触发时间挪走,再执行 ——
        //    不然这次还在跑,下一轮轮询又把它捞起来跑第二遍
        reschedule(automation, now);

        AiAutomationRunDO run = runService.createRun(automation, triggerKind, scheduledAt);
        if (run == null) {
            // 槽位已被占(别的进程/上一轮已经跑过)—— 不用再跑
            return;
        }
        if (live) {
            // ⚠️ 排队:这条留在 queued,上一次收工时由 startQueued 接上。
            //    这里立刻执行就又变成并发了 —— queue 档要的就是「不并发」。
            log.info("[automation] 排队等待上一次运行结束: automationId={} runId={}",
                    automation.getId(), run.getId());
            return;
        }
        runService.executeAsync(automation, run);
    }

    /**
     * 重新排期 —— 下次什么时候跑。
     *
     * @param automation 任务
     * @param now        当前时间
     */
    private void reschedule(AiAutomationDO automation, Instant now) {
        AutomationTriggerVO trigger = AutomationTriggerVO.fromJson(automation.getTrigger());
        Instant next = null;
        if (trigger != null) {
            try {
                next = triggerService.nextRunAt(trigger, now);
            } catch (RuntimeException e) {
                // ⚠️ 触发条件在库里被改坏了(不该发生)—— 记一条,别让调度器反复炸
                log.warn("[automation] 重算下次触发时间失败 id={}: {}", automation.getId(), e.getMessage());
            }
        }
        automationMapper.updateSchedule(automation.getId(), next);
    }
}
