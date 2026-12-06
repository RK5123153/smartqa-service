package com.smartqa.knowledge.runtime.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.Response;
import com.smartqa.knowledge.model.vo.runtime.*;
import com.smartqa.knowledge.runtime.service.RuntimeQueueService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.*;

/**
 * 任务队列控制器 —— <b>队列的真实宿主就是 knowledge</b>(向量化 worker 在本模块)。
 *
 * <p>⚠️ <b>路径前缀是 {@code /customer-service/runtime/**}</b>:
 * 网关的 {@code customer-service-knowledge} 那条 route 已经把 {@code /customer-service/**}
 * 整体指向 knowledge 了,所以这里<b>不需要新增网关路由</b>。
 *
 * <p>⚠️ <b>这些接口是「只读 + 少量动作」的</b>:不新建 MQ 消费框架、不新建队列表,
 * 队列状态是从业务表实时聚合出来的。
 */
@RestController
@RequestMapping("/customer-service/runtime")
@Tag(name = "任务队列", description = "/customer-service/runtime/** —— 知识入库任务队列的运行态")
public class RuntimeController {

    /**
     * 队列服务
     */
    @Resource
    private RuntimeQueueService runtimeQueueService;

    /**
     * 队列总览 —— 各条队列的实时统计 + 工作池 + 并发度。
     *
     * <p>⚠️ <b>数字全部来自真实表查询</b>;本项目没有的维度(归档数、实例数、模型限流)
     * 给 0 / false,含义是「该维度不存在」,不是编的数字。
     */
    @GetMapping("/queue/list")
    @Operation(summary = "任务队列总览",
            description = "各队列的实时统计 + 工作池并发度;没有的维度(归档/实例/模型限流)给 0 或 false")
    public Response<RuntimeQueuesVO> queueList() {
        return Response.success(runtimeQueueService.queues());
    }

    /**
     * 列队列里的任务 —— 游标分页。
     *
     * <p>⚠️ <b>队列名只有两个</b>:{@code vectorize}(向量化的文件)/ {@code upload}(分片上传会话);
     * 传别的报 20087。
     *
     * @param req 队列名 + 状态(可选)+ 游标(可选)+ 每页条数(可选)
     */
    @PostMapping("/task/list")
    @Operation(summary = "列队列里的任务",
            description = "队列名 vectorize/upload;状态 pending/active/completed/retry;游标分页")
    @ApiOperationLog(description = "列队列里的任务")
    public Response<RuntimeTaskListVO> taskList(@RequestBody RuntimeTaskListReqVO req) {
        return Response.success(runtimeQueueService.listTasks(req));
    }

    /**
     * 对任务执行一个动作。
     *
     * <p>⚠️ <b>动作支持情况是「能做什么才给什么」</b>:
     * {@code delete} / {@code run_now} 有真实实现;{@code cancel} 只对上传队列成立
     * (取消上传 = 删掉这次上传会话);向量队列里「处理中的任务」没有可执行的动作。
     *
     * @param req 队列名 + 任务 ID + 动作
     */
    @PostMapping("/task/action")
    @Operation(summary = "任务动作",
            description = "动作 cancel/run_now/delete;做不到的动作报 20089")
    @ApiOperationLog(description = "任务动作")
    public Response<Boolean> taskAction(@RequestBody RuntimeTaskActionReqVO req) {
        return Response.success(runtimeQueueService.action(req));
    }

    /**
     * 清理归档队列。
     *
     * <p>⚠️ <b>本项目的任务状态机里没有「归档」这一档</b>,所以这里返回真实的归档条数(0)——
     * 不编数字,也不会误删知识库文件。
     *
     * @param req 队列名
     */
    @PostMapping("/task/purge-archived")
    @Operation(summary = "清理归档队列",
            description = "本项目没有归档状态,恒返回 deleted=0;不会误删知识库文件")
    @ApiOperationLog(description = "清理归档队列")
    public Response<RuntimePurgeResultVO> purgeArchived(@RequestBody RuntimePurgeReqVO req) {
        return Response.success(runtimeQueueService.purgeArchived(req));
    }
}
