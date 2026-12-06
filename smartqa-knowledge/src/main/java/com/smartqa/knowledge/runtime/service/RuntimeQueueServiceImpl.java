package com.smartqa.knowledge.runtime.service;

import com.smartqa.common.config.CustomerServiceProperties;
import com.smartqa.common.config.RocketMqProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.knowledge.domain.dos.AiCustomerServiceFileStorageDO;
import com.smartqa.knowledge.domain.dos.AiCustomerServiceMdStorageDO;
import com.smartqa.knowledge.domain.mapper.AiCustomerServiceFileStorageMapper;
import com.smartqa.knowledge.domain.mapper.AiCustomerServiceMdStorageMapper;
import com.smartqa.knowledge.domain.mapper.RuntimeQueueMapper;
import com.smartqa.knowledge.enums.AiCustomerServiceFileStatusEnum;
import com.smartqa.knowledge.enums.AiCustomerServiceMdStatusEnum;
import com.smartqa.knowledge.event.AiCustomerServiceMdReadyEvent;
import com.smartqa.knowledge.model.vo.customer.MdDeleteReqVO;
import com.smartqa.knowledge.model.vo.customer.MdReVectorizeReqVO;
import com.smartqa.knowledge.model.vo.customer.UploadDeleteReqVO;
import com.smartqa.knowledge.model.vo.runtime.*;
import com.smartqa.knowledge.service.CustomerService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * 任务队列运行态的实现 —— <b>数据全部来自真实表查询,没有一个数字是编的</b>。
 *
 * <p>⚠️ <b>「没有队列表」这件事的代价</b>:
 * 本项目的任务就是「一个知识库文件」或「一次分片上传会话」,状态写在它们自己的
 * {@code status} 列上。于是每个队列的统计都是一条 {@code count(*) FILTER (WHERE status = ?)} ——
 * 没有「队列深度」这种需要额外维护的指标,也就不会出现「队列表和业务表对不上」的历史包袱。
 *
 * <p>⚠️ <b>采不到的维度一律给 0,绝不编</b>:
 * 「归档数」「重试数」「内存占用」「实例数」这些本项目没有对应概念的,
 * 字段值是 0(含义是「未采集 / 该维度不存在」),而不是拿真实数字去填一个语义不对的字段。
 */
@Service
@Slf4j
public class RuntimeQueueServiceImpl implements RuntimeQueueService {

    /**
     * 向量化队列 —— 队列里的任务是「知识库文件」
     */
    public static final String QUEUE_VECTORIZE = "vectorize";

    /**
     * 上传队列 —— 队列里的任务是「分片上传会话」
     */
    public static final String QUEUE_UPLOAD = "upload";

    /**
     * 工作池名 —— 本项目只有 knowledge 自己这一个池子
     */
    private static final String POOL_NAME = "knowledge-worker";

    /**
     * 默认每页条数
     */
    private static final int DEFAULT_PAGE_SIZE = 20;

    /**
     * 每页条数上限
     */
    private static final int MAX_PAGE_SIZE = 100;

    /**
     * 队列 Mapper
     */
    private final RuntimeQueueMapper queueMapper;

    /**
     * 知识库文件 Mapper
     */
    private final AiCustomerServiceMdStorageMapper mdMapper;

    /**
     * 上传会话 Mapper
     */
    private final AiCustomerServiceFileStorageMapper fileStorageMapper;

    /**
     * 客服业务(复用既有的删除 / 重新向量化能力,不重写一套)
     */
    private final CustomerService customerService;

    /**
     * 事件发布器 —— 「立刻重跑」用它走既有的就绪事件通道
     */
    private final ApplicationEventPublisher eventPublisher;

    /**
     * MQ 配置 —— worker 的真实消费线程数
     */
    private final RocketMqProperties rocketMqProperties;

    /**
     * 客服配置 —— 卡住任务的回收阈值
     */
    private final CustomerServiceProperties customerServiceProperties;

    /**
     * 本进程的角色:api(上传 + 兜底轮询)/ worker(消费消息做向量化)
     */
    private final String role;

    public RuntimeQueueServiceImpl(RuntimeQueueMapper queueMapper,
                                   AiCustomerServiceMdStorageMapper mdMapper,
                                   AiCustomerServiceFileStorageMapper fileStorageMapper,
                                   CustomerService customerService,
                                   ApplicationEventPublisher eventPublisher,
                                   RocketMqProperties rocketMqProperties,
                                   CustomerServiceProperties customerServiceProperties,
                                   @Value("${app.knowledge.role:api}") String role) {
        this.queueMapper = queueMapper;
        this.mdMapper = mdMapper;
        this.fileStorageMapper = fileStorageMapper;
        this.customerService = customerService;
        this.eventPublisher = eventPublisher;
        this.rocketMqProperties = rocketMqProperties;
        this.customerServiceProperties = customerServiceProperties;
        this.role = role;
    }

    /**
     * 向量化队列:库里的状态码 → 统一的状态词
     */
    private static String vectorizeState(Integer status) {
        AiCustomerServiceMdStatusEnum mdStatus = AiCustomerServiceMdStatusEnum.of(status);
        if (mdStatus == null) {
            return "retry";
        }
        return switch (mdStatus) {
            case PENDING -> "pending";
            case VECTORIZING -> "active";
            case COMPLETED -> "completed";
            case FAILED -> "retry";
        };
    }

    /**
     * 上传队列:库里的状态码 → 统一的状态词
     */
    private static String uploadState(Integer status) {
        AiCustomerServiceFileStatusEnum fileStatus = AiCustomerServiceFileStatusEnum.codeOf(status);
        if (fileStatus == null) {
            return "retry";
        }
        return switch (fileStatus) {
            case UPLOADING -> "active";
            case PENDING -> "pending";
            case VECTORIZING -> "active";
            case COMPLETED -> "completed";
            case FAILED -> "retry";
        };
    }

    /**
     * 状态词 → 该队列里对应的库状态码
     */
    private static List<Integer> statusCodes(String queue, String state) {
        if (state == null || state.trim().isEmpty()) {
            return null;
        }
        String normalized = state.trim().toLowerCase();
        if ("pending".equals(normalized)) {
            return QUEUE_VECTORIZE.equals(queue) ? List.of(0) : List.of(1);
        }
        if ("active".equals(normalized)) {
            return QUEUE_VECTORIZE.equals(queue) ? List.of(1) : List.of(0, 2);
        }
        if ("completed".equals(normalized)) {
            return QUEUE_VECTORIZE.equals(queue) ? List.of(2) : List.of(3);
        }
        if ("retry".equals(normalized)) {
            return QUEUE_VECTORIZE.equals(queue) ? List.of(3) : List.of(4);
        }
        throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(),
                "状态只能是 pending / active / completed / retry");
    }

    /**
     * 队列名校验
     */
    private static String requireQueue(String queue) {
        String normalized = (queue == null) ? "" : queue.trim().toLowerCase();
        if (!QUEUE_VECTORIZE.equals(normalized) && !QUEUE_UPLOAD.equals(normalized)) {
            throw new BizException(ResponseCodeEnum.QUEUE_NOT_FOUND);
        }
        return normalized;
    }

    // ────────────────────── 向量化队列的动作 ──────────────────────

    /**
     * 游标解析
     */
    private static Long parseCursor(String cursor) {
        if (cursor == null || cursor.trim().isEmpty()) {
            return null;
        }
        try {
            return Long.parseLong(cursor.trim());
        } catch (NumberFormatException e) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(), "游标格式不合法");
        }
    }

    // ────────────────────── 上传队列的动作 ──────────────────────

    /**
     * 任务 ID 解析
     */
    private static long parseTaskId(String taskId) {
        if (taskId == null || taskId.trim().isEmpty()) {
            throw new BizException(ResponseCodeEnum.TASK_NOT_FOUND);
        }
        try {
            return Long.parseLong(taskId.trim());
        } catch (NumberFormatException e) {
            throw new BizException(ResponseCodeEnum.TASK_NOT_FOUND);
        }
    }

    // ────────────────────── 内部方法 ──────────────────────

    /**
     * 每页条数
     */
    private static int pageSize(Integer requested) {
        if (requested == null || requested < 1) {
            return DEFAULT_PAGE_SIZE;
        }
        return Math.min(requested, MAX_PAGE_SIZE);
    }

    /**
     * 状态码数组 → JSON 数组文本
     */
    private static String toJsonArray(List<Integer> values) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(values.get(i));
        }
        return sb.append(']').toString();
    }

    /**
     * null 安全取值
     */
    private static long safe(Long value) {
        return (value == null) ? 0L : value;
    }

    @Override
    public RuntimeQueuesVO queues() {
        RuntimeQueueMapper.QueueStatRow vectorize = queueMapper.vectorizeStats();
        RuntimeQueueMapper.QueueStatRow upload = queueMapper.uploadStats();

        List<QueueStatVO> queues = List.of(
                toQueueStat(QUEUE_VECTORIZE, vectorize),
                toQueueStat(QUEUE_UPLOAD, upload));

        int concurrency = workerConcurrency();
        long active = safe(vectorize.getActive()) + safe(upload.getActive());
        RuntimeWorkerPoolVO pool = RuntimeWorkerPoolVO.builder()
                .name(POOL_NAME)
                .concurrency(concurrency)
                .queueCount(queues.size())
                // ⚠️ instances / clusterCapacity:本项目没有接注册中心统计集群实例,
                //    恒为 0(含义是「未采集」),不编
                .instances(0)
                .clusterCapacity(0L)
                .active(active)
                .utilization((concurrency > 0) ? ((double) active / (double) concurrency) : 0D)
                .build();

        return RuntimeQueuesVO.builder()
                .available(true)
                .upstreamConcurrency(concurrency)
                .parseConcurrency(concurrency)
                // ⚠️ wikiConcurrency:本项目没有 wiki 通道,恒为 0
                .wikiConcurrency(0)
                .pools(List.of(pool))
                .queues(queues)
                // ⚠️ 模型限流器:本项目没有,恒为 false + 空数组
                .modelLimiterAvailable(false)
                .models(List.<ModelRuntimeStatVO>of())
                .timestamp(System.currentTimeMillis())
                .build();
    }

    @Override
    public RuntimeTaskListVO listTasks(RuntimeTaskListReqVO req) {
        String queue = requireQueue(req.getQueue());
        List<Integer> statuses = statusCodes(queue, req.getState());
        Long cursor = parseCursor(req.getCursor());
        int pageSize = pageSize(req.getPageSize());

        // ⚠️ 多查一条用来判断「还有没有下一页」—— 查完再截掉
        List<RuntimeQueueMapper.RuntimeTaskRow> rows = fetchTasks(queue, statuses, cursor, pageSize + 1);
        boolean hasMore = rows.size() > pageSize;
        if (hasMore) {
            rows = new ArrayList<>(rows.subList(0, pageSize));
        }

        List<RuntimeTaskVO> tasks = new ArrayList<>(rows.size());
        for (RuntimeQueueMapper.RuntimeTaskRow row : rows) {
            tasks.add(toTask(queue, row));
        }
        String nextCursor = hasMore && !tasks.isEmpty() ? tasks.get(tasks.size() - 1).getId() : null;

        log.info("[runtime] 任务列表 queue={} state={} 返回 {} 条 hasMore={}",
                queue, req.getState(), tasks.size(), hasMore);
        return RuntimeTaskListVO.builder()
                .available(true)
                .tasks(tasks)
                .pageSize(pageSize)
                .hasMore(hasMore)
                .nextCursor(nextCursor)
                .build();
    }

    @Override
    public boolean action(RuntimeTaskActionReqVO req) {
        String queue = requireQueue(req.getQueue());
        String action = (req.getAction() == null) ? "" : req.getAction().trim();
        if (!"cancel".equals(action) && !"run_now".equals(action) && !"delete".equals(action)) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(),
                    "动作只能是 cancel / run_now / delete");
        }
        long taskId = parseTaskId(req.getTaskId());

        if (QUEUE_VECTORIZE.equals(queue)) {
            return actionOnVectorizeTask(taskId, action);
        }
        return actionOnUploadTask(taskId, action);
    }

    @Override
    public RuntimePurgeResultVO purgeArchived(RuntimePurgeReqVO req) {
        requireQueue(req.getQueue());
        // ⚠️ 本项目的任务状态机里**没有「归档」这一档**
        //    (只有待处理 / 向量化中 / 已完成 / 失败,见 AiCustomerServiceMdStatusEnum),
        //    所以「归档队列」里没有东西可清。
        //    ⚠️ 这里返回真实的归档条数(0)—— 不是编一个数字,也不是把「没实现」藏起来:
        //    真去删「已完成 / 失败」的任务,删的其实是知识库文件,那是另一个语义的事。
        log.info("[runtime] 清理归档队列 queue={}:本项目没有归档状态,无可清理项", req.getQueue());
        return RuntimePurgeResultVO.builder().success(true).deleted(0L).build();
    }

    private boolean actionOnVectorizeTask(long taskId, String action) {
        AiCustomerServiceMdStorageDO record = mdMapper.selectById(taskId);
        if (record == null || Boolean.TRUE.equals(record.getDeleted())) {
            throw new BizException(ResponseCodeEnum.TASK_NOT_FOUND);
        }
        AiCustomerServiceMdStatusEnum status = AiCustomerServiceMdStatusEnum.of(record.getStatus());

        if ("delete".equals(action)) {
            // ⚠️ 复用既有的删除逻辑:它会连磁盘文件、向量、这次上传留下的分片一起清掉 ——
            //    这些副作用自己重写一遍,必然和既有行为对不上。
            try {
                MdDeleteReqVO deleteReq = new MdDeleteReqVO();
                deleteReq.setId(taskId);
                customerService.deleteFile(deleteReq);
            } catch (BizException e) {
                throw new BizException(ResponseCodeEnum.TASK_ACTION_FAILED.getErrorCode(),
                        "删除任务失败:" + e.getErrorMessage());
            }
            log.info("[runtime] 删除向量化任务 id={}", taskId);
            return true;
        }

        if ("run_now".equals(action)) {
            if (status == AiCustomerServiceMdStatusEnum.VECTORIZING) {
                // ⚠️ 正在处理中的任务不能「再跑一遍」:worker 线程正拿着它干活,
                //    让它跑第二次 = embedding 接口白花钱 + 向量表里多一份重复的向量
                throw new BizException(ResponseCodeEnum.TASK_ACTION_FAILED.getErrorCode(),
                        "任务正在处理中,不能重复执行");
            }
            if (status == AiCustomerServiceMdStatusEnum.PENDING) {
                // 已经在队列里了,发个就绪事件让它别等轮询(轮询默认 15 秒一轮)
                publishReady(record);
                log.info("[runtime] 立刻重跑向量化任务 id={}(待处理 → 触发就绪事件)", taskId);
                return true;
            }
            // 已完成 / 失败:打回「待处理」再发事件(复用既有的「重新切分」能力)
            try {
                MdReVectorizeReqVO reReq = new MdReVectorizeReqVO();
                reReq.setId(taskId);
                customerService.reVectorize(reReq);
            } catch (BizException e) {
                throw new BizException(ResponseCodeEnum.TASK_ACTION_FAILED.getErrorCode(),
                        "重跑任务失败:" + e.getErrorMessage());
            }
            log.info("[runtime] 立刻重跑向量化任务 id={}(已重置为待处理)", taskId);
            return true;
        }

        // ⚠️ cancel:处理中的向量任务<b>没法中断</b> —— worker 线程把行攥在手里,
        //    打断它只会留下「状态是向量化中、内容却是半截」的脏数据。
        //    所以这一档在向量队列上不支持(前端也不会给这些任务亮「取消」按钮)。
        throw new BizException(ResponseCodeEnum.TASK_ACTION_FAILED.getErrorCode(),
                "向量化的任务不支持取消");
    }

    private boolean actionOnUploadTask(long taskId, String action) {
        AiCustomerServiceFileStorageDO session = fileStorageMapper.selectById(taskId);
        if (session == null || Boolean.TRUE.equals(session.getDeleted())) {
            throw new BizException(ResponseCodeEnum.TASK_NOT_FOUND);
        }
        AiCustomerServiceFileStatusEnum status = AiCustomerServiceFileStatusEnum.codeOf(session.getStatus());

        if ("cancel".equals(action) || "delete".equals(action)) {
            // ⚠️ 「取消上传」和「删除上传会话」在语义上就是同一件事:
            //    传一半不想要了 → 把会话(和它的分片)清掉。
            //    复用既有的删除能力 —— 它会把分片记录和磁盘上的分片目录一起清干净。
            try {
                UploadDeleteReqVO deleteReq = new UploadDeleteReqVO();
                deleteReq.setId(taskId);
                customerService.deleteUpload(deleteReq);
            } catch (BizException e) {
                throw new BizException(ResponseCodeEnum.TASK_ACTION_FAILED.getErrorCode(),
                        "取消上传失败:" + e.getErrorMessage());
            }
            log.info("[runtime] 取消/删除上传会话 id={} action={}", taskId, action);
            return true;
        }

        // run_now:上传会话不能「重跑」—— 重来一次就是重新传一遍(要重新走分片上传接口)
        throw new BizException(ResponseCodeEnum.TASK_ACTION_FAILED.getErrorCode(),
                "上传任务不支持重跑,请重新上传");
    }

    /**
     * 发就绪事件 —— 走的是既有的通道(订阅方会把消息投给 worker)
     */
    private void publishReady(AiCustomerServiceMdStorageDO record) {
        try {
            eventPublisher.publishEvent(new AiCustomerServiceMdReadyEvent(
                    record.getId(), record.getFilePath(), record.getOriginalFileName()));
        } catch (RuntimeException e) {
            // ⚠️ 发不出去不挡路:文件在库里是「待处理」,兜底轮询下一轮自然会领走它
            log.warn("[runtime] 发布就绪事件失败(id={}),交给轮询兜底:{}", record.getId(), e.getMessage());
        }
    }

    /**
     * worker 的真实并发度。
     *
     * <p>⚠️ <b>两种角色的并发来源不一样</b>:
     * <ul>
     *   <li>{@code worker} 角色:消费 MQ 的线程数({@code consume-thread-max});</li>
     *   <li>{@code api} 角色:兜底轮询是<b>单线程</b>的({@code @Scheduled(fixedDelay)}),
     *       所以并发度是 1。</li>
     * </ul>
     * 这是「真实的并发」,不是拍脑袋的数。
     */
    private int workerConcurrency() {
        if ("worker".equalsIgnoreCase(role)) {
            return rocketMqProperties.getConsumeThreadMax();
        }
        return 1;
    }

    /**
     * 一行统计 → 一个队列
     */
    private QueueStatVO toQueueStat(String name, RuntimeQueueMapper.QueueStatRow row) {
        long completed = safe(row.getCompleted());
        return QueueStatVO.builder()
                .name(name)
                .pool(POOL_NAME)
                // ⚠️ weight:本项目每个队列恒为 1 —— 结构性常量(只有一条队列,没有权重之分),不是统计值
                .weight(1)
                .size(safe(row.getSize()))
                .pending(safe(row.getPending()))
                .active(safe(row.getActive()))
                // ⚠️ scheduled / retry / archived:本项目的状态机里没有这三档,恒为 0
                .scheduled(0L)
                .retry(0L)
                .archived(0L)
                .completed(completed)
                .processed(completed)
                .failed(safe(row.getFailed()))
                // ⚠️ paused:本项目没有暂停开关,恒为 false
                .paused(false)
                .latencyMs(safe(row.getLatencyMs()))
                // ⚠️ memoryUsageBytes:没有采集 JVM 内存,恒为 0(含义是「未采集」)
                .memoryUsageBytes(0L)
                .build();
    }

    /**
     * 一行任务 → 一个任务 VO
     */
    private RuntimeTaskVO toTask(String queue, RuntimeQueueMapper.RuntimeTaskRow row) {
        boolean vectorize = QUEUE_VECTORIZE.equals(queue);
        String state = vectorize
                ? vectorizeState(row.getStatus())
                : uploadState(row.getStatus());
        Instant updateTime = row.getUpdateTime();
        return RuntimeTaskVO.builder()
                .id(row.getId())
                .queue(queue)
                .type(vectorize ? "vectorize" : "upload")
                .state(state)
                .allowedActions(allowedActions(queue, row.getStatus()))
                .lastError(row.getErrorMsg())
                .lastFailedAt(("retry".equals(state) || "failed".equals(state)) ? updateTime : null)
                // ⚠️ nextProcessAt / deadline:本项目没有调度器和截止时间,恒为 null
                .nextProcessAt(null)
                .startedAt("active".equals(state) ? updateTime : null)
                .completedAt("completed".equals(state) ? updateTime : null)
                .deadline(null)
                .enqueuedAt(row.getCreateTime())
                // ⚠️ retried / maxRetry:本项目没有重试计数,恒为 0
                .retried(0)
                .maxRetry(0)
                .isOrphaned(isOrphaned(row, state))
                .worker(role)
                .build();
    }

    /**
     * 这个任务是不是「孤儿」—— <b>真实算出来的</b>。
     *
     * <p>判定口径和 worker 的回收逻辑一致:状态是「向量化中」但已经超过回收阈值
     * 没动静了,说明处理它的进程八成已经没了,这个任务会永远卡着。
     */
    private Boolean isOrphaned(RuntimeQueueMapper.RuntimeTaskRow row, String state) {
        if (!"active".equals(state) || row.getUpdateTime() == null) {
            return Boolean.FALSE;
        }
        long staleSeconds = customerServiceProperties.getVectorize().getStaleTaskSeconds();
        Duration age = Duration.between(row.getUpdateTime(), Instant.now());
        return age.getSeconds() > staleSeconds;
    }

    /**
     * 这个任务允许的动作 —— <b>和实际能不能做一致</b>。
     *
     * <p>⚠️ 前端按这个数组渲染按钮:给一个做不到的动作,用户点了就是 20089。
     */
    private List<String> allowedActions(String queue, Integer status) {
        List<String> actions = new ArrayList<>(3);
        if (QUEUE_VECTORIZE.equals(queue)) {
            AiCustomerServiceMdStatusEnum mdStatus = AiCustomerServiceMdStatusEnum.of(status);
            if (mdStatus == AiCustomerServiceMdStatusEnum.PENDING) {
                // ⚠️ 「待处理」「向量化中」的文件不许删(worker 正拿着它干活),
                //    也不许重跑(会处理两遍)→ 只有「立刻跑」这一个动作
                actions.add("run_now");
            } else if (mdStatus == AiCustomerServiceMdStatusEnum.VECTORIZING) {
                // 正在处理中:什么都不给
                return List.of();
            } else {
                actions.add("run_now");
                actions.add("delete");
            }
            return actions;
        }
        AiCustomerServiceFileStatusEnum fileStatus = AiCustomerServiceFileStatusEnum.codeOf(status);
        if (fileStatus == AiCustomerServiceFileStatusEnum.UPLOADING) {
            actions.add("cancel");
            actions.add("delete");
        } else if (fileStatus == AiCustomerServiceFileStatusEnum.FAILED) {
            actions.add("delete");
        } else {
            // ⚠️ 已合并 / 处理中的会话:删除它等于把知识库文件也带走(既有接口会拒),
            //    所以不给动作
            return List.of();
        }
        return actions;
    }

    /**
     * 查任务
     */
    private List<RuntimeQueueMapper.RuntimeTaskRow> fetchTasks(String queue,
                                                               List<Integer> statuses,
                                                               Long cursor,
                                                               int limit) {
        String statusJson = (statuses == null) ? null : toJsonArray(statuses);
        if (QUEUE_VECTORIZE.equals(queue)) {
            return queueMapper.listVectorizeTasks(statusJson, cursor, limit);
        }
        return queueMapper.listUploadTasks(statusJson, cursor, limit);
    }
}
