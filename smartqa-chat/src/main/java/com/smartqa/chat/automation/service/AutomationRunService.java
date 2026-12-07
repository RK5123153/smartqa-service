package com.smartqa.chat.automation.service;

import com.smartqa.chat.domain.dos.AiAutomationDO;
import com.smartqa.chat.domain.dos.AiAutomationGrantDO;
import com.smartqa.chat.domain.dos.AiAutomationRunDO;
import com.smartqa.chat.domain.mapper.AiAutomationGrantMapper;
import com.smartqa.chat.domain.mapper.AiAutomationMapper;
import com.smartqa.chat.domain.mapper.AiAutomationRunMapper;
import com.smartqa.chat.model.vo.automation.AutomationLimitsVO;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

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

    /**
     * 真正调模型的那一层 —— 只在设了 {@code limits.maxDurationMinutes} 时才用。
     *
     * <p>⚠️ <b>为什么要单独一个池</b>:超时是靠 {@code Future.get(timeout)} 实现的,
     * 被超时的那次调用可能还占着线程(见 {@link #runWithTimeout})。
     * 放在 {@link #executor} 里的话,两次超时就能把 2 个执行线程全占死,后面的运行再也起不来。
     */
    private final ExecutorService callExecutor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "automation-call");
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
        callExecutor.shutdownNow();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
            callExecutor.awaitTermination(5, TimeUnit.SECONDS);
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
            // ── 0. 认领:抢不到就说明别的线程已经在跑它 / 它已被取消 ──
            if (runMapper.claimQueued(run.getId(), startedAt) == 0) {
                log.info("[automation] 运行已被别的线程认领或已取消,跳过 runId={}", run.getId());
                return;
            }

            // ── 1. 权限档位:confirm 要先有人放行 ──
            //    只认「promptId 与本次运行对得上」的那条授权 —— 有任意一条 grant 就放行
            //    等于一条乱填的 grant 永久免掉该自动化的审批。
            if (ACCESS_LEVEL_CONFIRM.equals(automation.getAccessLevel())) {
                AiAutomationGrantDO grant = grantFor(automation.getId(), run.getPendingPromptId());
                if (grant == null) {
                    markAwaitingApproval(automation, run);
                    return;
                }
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

            String answer = runWithTimeout(automation, instruction, sessionId);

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
            startQueued(run.getAutomationId());
        }
        return runMapper.selectAlive(run.getId());
    }

    /**
     * 授权放行之后,把<b>正在等这个 promptId</b> 的那次运行重新推上队列。
     *
     * <p>⚠️ <b>只放行 promptId 对得上的那一条</b>:按自动化整批放行的话,
     * 一次授权会把同一自动化下别的、还没人批的运行一起放出去。
     *
     * @param automationId 自动化 ID
     * @param promptId     被放行的 promptId
     * @return 被放行的运行条数
     */
    public int releaseAwaiting(String automationId, String promptId) {
        AiAutomationDO automation = automationMapper.selectAlive(automationId);
        if (automation == null) {
            return 0;
        }
        int released = 0;
        for (AiAutomationRunDO run : runMapper.listAwaitingApproval(automationId)) {
            if (promptId == null || !promptId.equals(run.getPendingPromptId())) {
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

    /**
     * 排队中的运行有几条 —— {@code overlap_policy=queue} 要「最多排一条」。
     *
     * @param automationId 自动化 ID
     * @return 排队中的条数
     */
    public long queuedCount(String automationId) {
        return runMapper.countQueued(automationId);
    }

    /**
     * 这个 promptId 是不是本自动化下某次运行<b>正在等</b>放行的那个。
     *
     * <p>⚠️ <b>{@code grant/create} 的准入闸</b>:不校验就等于允许随便填一个字符串建出授权,
     * 而授权是「免掉人工审批」的凭证。
     *
     * @param automationId 自动化 ID
     * @param promptId     待校验的 promptId
     * @return true = 确有运行在等它
     */
    public boolean isAwaitingPrompt(String automationId, String promptId) {
        if (promptId == null || promptId.isBlank()) {
            return false;
        }
        for (AiAutomationRunDO run : runMapper.listAwaitingApproval(automationId)) {
            if (promptId.equals(run.getPendingPromptId())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 起跑下一条排队的运行 —— 前一次收工后调用。
     *
     * <p>⚠️ <b>暂停的自动化不再起跑</b>(与 WeKnora 不同):用户点了暂停就该真的停,
     * 把暂停前排进去的那条再拉起来跑会让「暂停」看起来没生效。
     *
     * @param automationId 自动化 ID
     * @return true = 起跑了一条
     */
    public boolean startQueued(String automationId) {
        AiAutomationDO automation = automationMapper.selectAlive(automationId);
        if (automation == null || !Boolean.TRUE.equals(automation.getEnabled())) {
            return false;
        }
        AiAutomationRunDO next = runMapper.selectOldestQueued(automationId);
        if (next == null) {
            return false;
        }
        executeAsync(automation, next);
        return true;
    }

    /**
     * 调度轮询兜底:把「排着队但没人占着自动化」的那些起起来。
     *
     * <p>正常链路是收工时立刻起下一条;这里兜的是「收工那步抛异常 / 进程重启」留下的孤儿。
     *
     * @param limit 一轮最多处理多少个自动化
     * @return 起跑的条数
     */
    public int startOrphanedQueued(int limit) {
        int started = 0;
        for (String automationId : runMapper.listStartableAutomationIds(limit)) {
            if (startQueued(automationId)) {
                started++;
            }
        }
        return started;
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
        if (run.getPendingPromptId() == null || run.getPendingPromptId().isBlank()) {
            // ⚠️ 这个 promptId 是「本次运行要等的那张审批单」的编号,grant/create 只能凭它放行。
            //    已经有过就保留 —— 重新生成会让用户手里那张单子失效,再也放行不了。
            run.setPendingPromptId(UUID.randomUUID().toString());
        }
        runMapper.updateRow(run);
        setActiveStatus(automation, STATUS_AWAITING_APPROVAL);
        notificationService.notify(NotificationService.KIND_APPROVAL,
                "自动化等待人工放行",
                "自动化「" + automation.getName() + "」的这次运行需要人工确认后才能继续。",
                payload(automation, run), automation.getOwnerUserId());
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
                    payload(automation, run), automation.getOwnerUserId());
        }
        startQueued(automation.getId());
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
                payload(automation, run), automation.getOwnerUserId());
        if (autoPaused) {
            notificationService.notify(NotificationService.KIND_PAUSED,
                    "自动化已自动暂停",
                    "自动化「" + automation.getName() + "」连续失败 " + failures + " 次,已自动暂停。",
                    payload(automation, run), automation.getOwnerUserId());
        }
        // ⚠️ 自动暂停后 startQueued 自己会拒绝起跑 —— 暂停了就不该再跑
        startQueued(automation.getId());
    }

    private void markCancelled(AiAutomationDO automation, AiAutomationRunDO run) {
        run.setStatus(STATUS_CANCELLED);
        run.setFinishedAt(Instant.now());
        run.setCancelRequested(true);
        runMapper.updateRow(run);

        automation.setLastRunStatus(STATUS_CANCELLED);
        automation.setActiveRunStatus(null);
        automationMapper.updateRunState(automation);
        startQueued(automation.getId());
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

    /**
     * 找「放行本次运行」的那条授权 —— <b>promptId 必须对得上</b>。
     *
     * @param automationId 自动化 ID
     * @param promptId     本次运行正在等的 promptId(新建的运行为空)
     * @return 授权;没有对得上的就返回 null(调用方据此停等审批)
     */
    private AiAutomationGrantDO grantFor(String automationId, String promptId) {
        if (promptId == null || promptId.isBlank()) {
            return null;
        }
        return grantMapper.selectByKey(automationId, promptId);
    }

    /**
     * 跑模型 —— 设了 {@code limits.maxDurationMinutes} 就带超时。
     *
     * <p>⚠️ <b>超时的保证范围要说清楚</b>:{@code Future.get(timeout)} 只能保证「到点就把这次运行结算成
     * failed、线程不再等它」,底层那次模型调用不保证真的被打断(Spring AI 的阻塞调用不认中断)。
     * 所以这是<b>运行级别的兜底</b>,不是服务端算力的硬上限 —— 要硬上限得在模型客户端那一层加超时。
     *
     * <p>⚠️ <b>没设上限就不套超时</b>:WeKnora 有 30 分钟默认值,这里故意不加,
     * 免得给所有存量自动化凭空加一个它们没配过的上限。
     *
     * @param automation  自动化任务
     * @param instruction 渲染后的指令
     * @param sessionId   会话 ID
     * @return 模型正文
     */
    private String runWithTimeout(AiAutomationDO automation, String instruction, String sessionId) {
        int minutes = maxDurationMinutes(automation);
        if (minutes <= 0) {
            return runner.execute(automation, instruction, sessionId);
        }
        Future<String> future = callExecutor.submit(() -> runner.execute(automation, instruction, sessionId));
        try {
            return future.get(minutes, TimeUnit.MINUTES);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new IllegalStateException("本次运行超过 limits.maxDurationMinutes(" + minutes + " 分钟),已终止");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException re) {
                throw re;
            }
            throw new IllegalStateException(cause == null ? e.toString() : cause.toString(), cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            throw new IllegalStateException("运行被中断");
        }
    }

    /**
     * 这次运行的时间上限(分钟);0 = 不限。
     *
     * <p>⚠️ <b>不含排队和等审批的时间</b> —— 只算「模型真的在跑」的那一段(和 WeKnora 一致)。
     */
    private int maxDurationMinutes(AiAutomationDO automation) {
        AutomationLimitsVO limits = AutomationLimitsVO.fromJson(automation.getLimits());
        if (limits == null || limits.getMaxDurationMinutes() == null) {
            return 0;
        }
        return limits.getMaxDurationMinutes();
    }
}
