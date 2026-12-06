package com.smartqa.chat.automation.service;

import com.smartqa.chat.domain.dos.AiAutomationDO;
import com.smartqa.chat.domain.dos.AiAutomationGrantDO;
import com.smartqa.chat.domain.dos.AiAutomationRunDO;
import com.smartqa.chat.domain.mapper.AiAutomationGrantMapper;
import com.smartqa.chat.domain.mapper.AiAutomationMapper;
import com.smartqa.chat.domain.mapper.AiAutomationRunMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * 自动化运行的编排 —— 建运行记录、后台执行、结算状态。
 *
 * <p>⚠️ <b>状态机只有这几个状态</b>(契约 §6.1 的 8 值枚举):
 * <pre>
 *   queued ──► running ──► succeeded
 *      │           │
 *      │           ├──► failed
 *      │           └──► cancelled     (收到过取消请求)
 *      └──► awaiting_approval ──► queued(授权放行后)
 *                    └──► cancelled
 *   skipped(重叠策略跳过时留一条痕迹)
 * </pre>
 *
 * <p>⚠️ <b>执行是异步的</b>:接口立刻返回「已排队」的运行记录,
 * 真正跑模型在后台线程上 —— 一次自动化可能跑好几分钟,不能把 HTTP 线程占住。
 */
@Service
public class AutomationRunService {

    /**
     * 状态:排队中
     */
    public static final String STATUS_QUEUED = "queued";
    /**
     * 状态:跑起来了
     */
    public static final String STATUS_RUNNING = "running";
    /**
     * 状态:等人工放行
     */
    public static final String STATUS_AWAITING_APPROVAL = "awaiting_approval";
    /**
     * 状态:成功
     */
    public static final String STATUS_SUCCEEDED = "succeeded";
    /**
     * 状态:失败
     */
    public static final String STATUS_FAILED = "failed";
    /**
     * 状态:已取消
     */
    public static final String STATUS_CANCELLED = "cancelled";
    /**
     * 状态:被跳过(重叠策略)
     */
    public static final String STATUS_SKIPPED = "skipped";
    /**
     * 触发方式:排期触发
     */
    public static final String TRIGGER_SCHEDULE = "schedule";
    /**
     * 触发方式:手动触发
     */
    public static final String TRIGGER_MANUAL = "manual";
    /**
     * 触发方式:补跑(服务宕机期间漏掉的槽位)
     */
    public static final String TRIGGER_MISFIRE = "misfire";
    /**
     * 连续失败多少次自动暂停
     */
    public static final int AUTO_PAUSE_THRESHOLD = 3;
    /**
     * 会话模式:每次运行开一个新会话
     */
    public static final String SESSION_MODE_PER_RUN = "per_run";
    /**
     * 会话模式:复用固定会话
     */
    public static final String SESSION_MODE_PERSISTENT = "persistent";
    /**
     * 权限档位:要人工放行
     */
    public static final String ACCESS_LEVEL_CONFIRM = "confirm";
    private static final Logger log = LoggerFactory.getLogger(AutomationRunService.class);
    private final AiAutomationMapper automationMapper;

    private final AiAutomationRunMapper runMapper;

    private final AiAutomationGrantMapper grantMapper;

    private final AutomationRunner runner;

    private final AutomationTemplateService templateService;

    private final NotificationService notificationService;

    /**
     * 后台执行线程池 —— 固定 2 个线程(够跑两条并发的自动化,又不至于把机器压垮)。
     *
     * <p>⚠️ 不用 {@code @Async}:那个要靠代理生效,同一个类里自调用是不行的,
     * 而且默认线程池是整个应用共用的,自动化这种「可能跑很久」的任务不该跟别的业务抢。
     */
    private final ExecutorService executor = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "automation-runner");
        t.setDaemon(true);
        return t;
    });

    public AutomationRunService(AiAutomationMapper automationMapper, AiAutomationRunMapper runMapper,
                                AiAutomationGrantMapper grantMapper, AutomationRunner runner,
                                AutomationTemplateService templateService,
                                NotificationService notificationService) {
        this.automationMapper = automationMapper;
        this.runMapper = runMapper;
        this.grantMapper = grantMapper;
        this.runner = runner;
        this.templateService = templateService;
        this.notificationService = notificationService;
    }

    private static Map<String, Object> payload(AiAutomationDO automation, AiAutomationRunDO run) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("automationId", automation == null ? null : automation.getId());
        map.put("automationName", automation == null ? null : automation.getName());
        map.put("runId", run == null ? null : run.getId());
        return map;
    }

    /**
     * 收工时把线程池关掉 —— 不然进程退不出去(Spring 上下文关了但非守护线程还在)。
     */
    @PreDestroy
    public void shutdown() {
        executor.shutdownNow();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 建一条运行记录 —— 并把自动化任务标成「有活跃运行」。
     *
     * @param automation  自动化任务
     * @param triggerKind 触发方式(schedule / manual / misfire)
     * @param scheduledAt 排期时间
     * @return 运行记录;<b>槽位已经被占</b>(唯一索引撞了)时返回 null
     */
    public AiAutomationRunDO createRun(AiAutomationDO automation, String triggerKind, Instant scheduledAt) {
        AiAutomationRunDO run = AiAutomationRunDO.builder()
                .id(UUID.randomUUID().toString())
                .automationId(automation.getId())
                .scheduledAt(scheduledAt)
                .triggerKind(triggerKind)
                .status(STATUS_QUEUED)
                .cancelRequested(false)
                .deleted(false)
                .build();
        if (runMapper.insertRow(run) == 0) {
            // ⚠️ 撞上唯一索引 = 这个槽位已经跑过了(轮询重入 / 重启后补扫),跳过
            log.warn("[automation] 槽位已被占用,跳过: automationId={} scheduledAt={} kind={}",
                    automation.getId(), scheduledAt, triggerKind);
            return null;
        }
        markQueued(automation, run);
        return run;
    }

    /**
     * 丢到后台跑。
     *
     * @param automation 自动化任务
     * @param run        运行记录
     */
    public void executeAsync(AiAutomationDO automation, AiAutomationRunDO run) {
        try {
            executor.submit(() -> execute(automation, run));
        } catch (RuntimeException e) {
            log.error("[automation] 提交后台执行失败 runId={}: {}", run.getId(), e.getMessage());
            markFailed(automation, run, "提交后台执行失败:" + e.getMessage());
        }
    }

    /**
     * 真正执行一次 —— 在后台线程上跑。
     *
     * @param automation 自动化任务
     * @param run        运行记录
     */
    public void execute(AiAutomationDO automation, AiAutomationRunDO run) {
        Instant startedAt = Instant.now();
        try {
            // ── 1. 权限档位:confirm 要先有人放行 ──
            if (ACCESS_LEVEL_CONFIRM.equals(automation.getAccessLevel())) {
                AiAutomationGrantDO grant = latestGrant(automation.getId());
                if (grant == null) {
                    markAwaitingApproval(automation, run);
                    return;
                }
                run.setPendingPromptId(grant.getPromptId());
                runMapper.updateRow(run);
                grantMapper.touchLastUsed(grant.getId());
            }

            // ── 2. 开一个会话(每次运行都开新的)──
            String sessionId = sessionIdOf(automation, run);

            // ── 3. 渲染指令 ──
            String instruction = templateService.render(automation, run, startedAt);
            instruction = withLastResult(automation, instruction);

            // ── 4. 跑 ──
            run.setStatus(STATUS_RUNNING);
            run.setStartedAt(startedAt);
            run.setSessionId(sessionId);
            runMapper.updateRow(run);
            setActiveStatus(automation, STATUS_RUNNING);

            String answer = runner.execute(automation, instruction, sessionId);

            // ── 5. 结算 ──
            if (isCancelRequested(run.getId())) {
                markCancelled(automation, run);
                return;
            }
            markSucceeded(automation, run, answer);
        } catch (Exception e) {
            log.warn("[automation] 运行失败 runId={}: {}", run.getId(), e.getMessage());
            markFailed(automation, run, e.getMessage() == null ? e.toString() : e.getMessage());
        }
    }

    /**
     * 取消一次运行。
     *
     * <p>⚠️ <b>正在跑的没法真的打断</b>(模型调用是阻塞的):这种情况只置
     * {@code cancel_requested} 标记,跑完之后发现标记就被判成 cancelled。
     * 排队中 / 等审批的直接立刻置为 cancelled。
     *
     * @param run 运行记录
     * @return 取消之后的运行记录
     */
    public AiAutomationRunDO cancel(AiAutomationRunDO run) {
        runMapper.requestCancel(run.getId());
        if (STATUS_QUEUED.equals(run.getStatus()) || STATUS_AWAITING_APPROVAL.equals(run.getStatus())) {
            run.setStatus(STATUS_CANCELLED);
            run.setFinishedAt(Instant.now());
            run.setCancelRequested(true);
            runMapper.updateRow(run);
            clearActiveStatus(run.getAutomationId());
        }
        return runMapper.selectAlive(run.getId());
    }

    /**
     * 授权放行之后,把等审批的运行重新推上队列。
     *
     * @param automationId 自动化 ID
     * @return 被放行的运行条数
     */
    public int releaseAwaiting(String automationId) {
        List<AiAutomationRunDO> waiting = runMapper.listAwaitingApproval(automationId);
        int released = 0;
        for (AiAutomationRunDO run : waiting) {
            AiAutomationDO automation = automationMapper.selectAlive(automationId);
            if (automation == null) {
                continue;
            }
            run.setStatus(STATUS_QUEUED);
            runMapper.updateRow(run);
            setActiveStatus(automation, STATUS_QUEUED);
            executeAsync(automation, run);
            released++;
        }
        return released;
    }

    /**
     * 记一条「被跳过」的运行痕迹 —— 重叠策略 skip 时用。
     *
     * <p>⚠️ 留痕是有意义的:用户问「我 9 点那次怎么没跑」,运行历史里能看见
     * 「因为上一次还没结束所以跳过了」,比什么都查不到强。
     *
     * @param automation  自动化任务
     * @param scheduledAt 槽位时间
     * @param reason      跳过原因
     */
    public void markSkipped(AiAutomationDO automation, Instant scheduledAt, String reason) {
        AiAutomationRunDO run = AiAutomationRunDO.builder()
                .id(UUID.randomUUID().toString())
                .automationId(automation.getId())
                .scheduledAt(scheduledAt)
                .triggerKind(TRIGGER_SCHEDULE)
                .status(STATUS_SKIPPED)
                .cancelRequested(false)
                .error(reason)
                .finishedAt(Instant.now())
                .deleted(false)
                .build();
        runMapper.insertRow(run);
    }

    // ─────────────────── 内部:状态流转 ───────────────────

    /**
     * 当前有没有「还在跑」的运行。
     *
     * @param automationId 自动化 ID
     * @return 活跃运行;没有时 null
     */
    public AiAutomationRunDO activeRun(String automationId) {
        return runMapper.selectActive(automationId);
    }

    private void markQueued(AiAutomationDO automation, AiAutomationRunDO run) {
        automation.setLastRunAt(Instant.now());
        automation.setLastRunStatus(STATUS_QUEUED);
        setActiveStatus(automation, STATUS_QUEUED);
        automationMapper.updateRunState(automation);
    }

    private void markAwaitingApproval(AiAutomationDO automation, AiAutomationRunDO run) {
        run.setStatus(STATUS_AWAITING_APPROVAL);
        run.setStartedAt(Instant.now());
        runMapper.updateRow(run);
        setActiveStatus(automation, STATUS_AWAITING_APPROVAL);
        notificationService.notify(NotificationService.KIND_APPROVAL,
                "自动化等待人工放行",
                "自动化「" + automation.getName() + "」的这次运行需要人工确认后才能继续。",
                payload(automation, run));
    }

    private void markSucceeded(AiAutomationDO automation, AiAutomationRunDO run, String answer) {
        Instant finishedAt = Instant.now();
        run.setStatus(STATUS_SUCCEEDED);
        run.setAnswer(answer);
        run.setFinishedAt(finishedAt);
        runMapper.updateRow(run);

        automation.setLastRunStatus(STATUS_SUCCEEDED);
        automation.setLastSuccessAt(finishedAt);
        automation.setConsecutiveFailures(0);
        automation.setActiveRunStatus(null);
        automation.setPausedReason(null);
        automationMapper.updateRunState(automation);

        if (Boolean.TRUE.equals(automation.getNotifyOnSuccess())) {
            notificationService.notify(NotificationService.KIND_SUCCESS,
                    "自动化运行成功",
                    "自动化「" + automation.getName() + "」已跑完。",
                    payload(automation, run));
        }
    }

    private void markFailed(AiAutomationDO automation, AiAutomationRunDO run, String error) {
        Instant finishedAt = Instant.now();
        run.setStatus(STATUS_FAILED);
        run.setError(error);
        run.setFinishedAt(finishedAt);
        runMapper.updateRow(run);

        int failures = (automation.getConsecutiveFailures() == null ? 0 : automation.getConsecutiveFailures()) + 1;
        automation.setLastRunStatus(STATUS_FAILED);
        automation.setConsecutiveFailures(failures);
        automation.setActiveRunStatus(null);
        boolean autoPaused = failures >= AUTO_PAUSE_THRESHOLD;
        if (autoPaused) {
            automation.setEnabled(false);
            automation.setPausedReason("连续失败 " + failures + " 次,已自动暂停");
        }
        automationMapper.updateRunState(automation);

        notificationService.notify(NotificationService.KIND_FAILED,
                "自动化运行失败",
                "自动化「" + automation.getName() + "」运行失败:" + error,
                payload(automation, run));
        if (autoPaused) {
            notificationService.notify(NotificationService.KIND_PAUSED,
                    "自动化已自动暂停",
                    "自动化「" + automation.getName() + "」连续失败 " + failures + " 次,已自动暂停。",
                    payload(automation, run));
        }
    }

    private void markCancelled(AiAutomationDO automation, AiAutomationRunDO run) {
        run.setStatus(STATUS_CANCELLED);
        run.setFinishedAt(Instant.now());
        run.setCancelRequested(true);
        runMapper.updateRow(run);

        automation.setLastRunStatus(STATUS_CANCELLED);
        automation.setActiveRunStatus(null);
        automationMapper.updateRunState(automation);
    }

    private void setActiveStatus(AiAutomationDO automation, String status) {
        automation.setActiveRunStatus(status);
        automationMapper.updateRunState(automation);
    }

    private void clearActiveStatus(String automationId) {
        AiAutomationDO automation = automationMapper.selectAlive(automationId);
        if (automation == null) {
            return;
        }
        automation.setActiveRunStatus(null);
        automationMapper.updateRunState(automation);
    }

    private boolean isCancelRequested(String runId) {
        AiAutomationRunDO latest = runMapper.selectAlive(runId);
        return latest != null && Boolean.TRUE.equals(latest.getCancelRequested());
    }

    /**
     * 本次运行用哪个会话。
     *
     * <p>⚠️ {@code per_run}(默认)每次开一个新会话 —— 自动化产出的消息挂在这个会话上,
     * 天然能和产物库对齐;{@code persistent} 复用固定会话(适合「持续追问同一个话题」的场景)。
     */
    private String sessionIdOf(AiAutomationDO automation, AiAutomationRunDO run) {
        if (SESSION_MODE_PERSISTENT.equals(automation.getSessionMode())
                && automation.getPersistentSessionId() != null
                && !automation.getPersistentSessionId().isBlank()) {
            return automation.getPersistentSessionId();
        }
        return "auto-" + UUID.randomUUID();
    }

    /**
     * {@code carry_last_result=true} 时,把上一次的产出带在指令前面。
     *
     * @param automation  自动化任务
     * @param instruction 渲染后的指令
     * @return 加上「上一次结果」的指令
     */
    private String withLastResult(AiAutomationDO automation, String instruction) {
        if (!Boolean.TRUE.equals(automation.getCarryLastResult())) {
            return instruction;
        }
        AiAutomationRunDO last = runMapper.selectLastSucceeded(automation.getId());
        if (last == null || last.getAnswer() == null || last.getAnswer().isBlank()) {
            return instruction;
        }
        return "上一次运行的结果:\n" + last.getAnswer() + "\n\n本次任务:\n" + instruction;
    }

    private AiAutomationGrantDO latestGrant(String automationId) {
        List<AiAutomationGrantDO> grants = grantMapper.listByAutomation(automationId);
        return grants.isEmpty() ? null : grants.get(0);
    }
}
