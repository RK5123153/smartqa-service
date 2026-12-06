package com.smartqa.chat.automation.controller;

import com.smartqa.chat.automation.service.AutomationService;
import com.smartqa.chat.model.vo.automation.*;
import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 自动化任务控制器 —— 契约 §6.3 的 C-1 … C-14。
 *
 * <p>⚠️ <b>路径前缀 {@code /v13/automation/**}</b>:网关有一条
 * {@code automation-tasks} 的 route 指向 {@code lb://smartqa-chat},
 * 前端两种形态都发({@code /v13/automation/xxx} 和 {@code /api/v13/automation/xxx}),
 * 网关的 {@code RewritePath} 会把 {@code /api} 剥掉。
 *
 * <p>⚠️ <b>方法统一 POST + body 传 ID</b>:和前端现有调用风格一致
 * (对齐 {@code /customer-service/knowledge-base/create} 的「资源 + 动作」)。
 *
 * <p>⚠️ <b>失败不走信封</b>:业务错误抛 {@code BizException},
 * 由全局 advice 转成 Spring 默认形状 —— 这里不自己拼错误体。
 */
@RestController
@RequestMapping("/v13/automation")
@Tag(name = "自动化 · 定时任务", description = "/v13/automation/** —— 自动化任务的增删改查 / 启停 / 立即运行 / 运行历史 / 授权")
public class AutomationController {

    private final AutomationService automationService;

    public AutomationController(AutomationService automationService) {
        this.automationService = automationService;
    }

    /**
     * 枚举取值域 —— <b>新增端点</b>,给前端渲染下拉用。
     *
     * <p>sessionMode / misfirePolicy / overlapPolicy / accessLevel 这四个字段以前既不校验也不暴露取值域,
     * 前端不知道合法值有哪些,只敢做自由文本输入。现在服务端校验 + 这里下发取值域,
     * 前端可以直接拿 {@code {value, label}} 渲染下拉,不用自己维护一份中文文案。
     *
     * <p>⚠️ 纯新增,不改动任何既有端点的契约。
     *
     * @return {@code {sessionModes, misfirePolicies, overlapPolicies, accessLevels}},每项是 {@code {value, label}}
     */
    @GetMapping("/options")
    @Operation(summary = "枚举取值域", description = "自动化任务四个枚举字段的合法取值(带中文 label),供前端渲染下拉")
    @ApiOperationLog(description = "自动化枚举取值域")
    public Response<Map<String, Object>> options() {
        return Response.success(AutomationOptions.asMap());
    }

    /**
     * 列表 —— C-1。
     *
     * @param req 入参(启用状态 / 关键词 / 分页)
     * @return 一页自动化任务
     */
    @PostMapping("/list")
    @Operation(summary = "自动化任务列表", description = "按启用状态和关键词分页查询自动化任务")
    public PageResponse<AutomationVO> list(@RequestBody @Valid AutomationListReqVO req) {
        return automationService.list(req);
    }

    /**
     * 详情 —— C-2。
     *
     * @param req 入参(自动化 ID)
     * @return 自动化任务
     */
    @PostMapping("/detail")
    @Operation(summary = "自动化任务详情", description = "按 ID 查一条自动化任务")
    @ApiOperationLog(description = "查询自动化任务详情")
    public Response<AutomationVO> detail(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.detail(req.getId()));
    }

    /**
     * 新建 —— C-3。
     *
     * @param req 入参
     * @return 建好的自动化任务
     */
    @PostMapping("/create")
    @Operation(summary = "新建自动化任务", description = "cron 表达式非法会返回 20054")
    @ApiOperationLog(description = "新建自动化任务")
    public Response<AutomationVO> create(@RequestBody @Valid AutomationCreateReqVO req) {
        return Response.success(automationService.create(req));
    }

    /**
     * 编辑 —— C-4(没传的字段保持原值)。
     *
     * @param req 入参
     * @return 改完的自动化任务
     */
    @PostMapping("/update")
    @Operation(summary = "编辑自动化任务", description = "局部更新:没传的字段保持原值")
    @ApiOperationLog(description = "编辑自动化任务")
    public Response<AutomationVO> update(@RequestBody @Valid AutomationUpdateReqVO req) {
        return Response.success(automationService.update(req));
    }

    /**
     * 删除 —— C-5。
     *
     * @param req 入参(自动化 ID)
     * @return true = 删掉了
     */
    @PostMapping("/delete")
    @Operation(summary = "删除自动化任务", description = "有运行中的任务时返回 20057")
    @ApiOperationLog(description = "删除自动化任务")
    public Response<Boolean> delete(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.delete(req.getId()));
    }

    /**
     * 暂停 —— C-6。
     *
     * @param req 入参(自动化 ID)
     * @return 暂停后的自动化任务
     */
    @PostMapping("/pause")
    @Operation(summary = "暂停自动化任务", description = "暂停后不再按计划触发")
    @ApiOperationLog(description = "暂停自动化任务")
    public Response<AutomationVO> pause(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.pause(req.getId()));
    }

    /**
     * 恢复 —— C-7(重新从现在排期,不补跑错过的)。
     *
     * @param req 入参(自动化 ID)
     * @return 恢复后的自动化任务
     */
    @PostMapping("/resume")
    @Operation(summary = "恢复自动化任务", description = "重新从现在排期,暂停期间错过的运行不补跑")
    @ApiOperationLog(description = "恢复自动化任务")
    public Response<AutomationVO> resume(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.resume(req.getId()));
    }

    /**
     * 立即运行 —— C-8。
     *
     * @param req 入参(自动化 ID)
     * @return 本次运行记录(排队中)
     */
    @PostMapping("/run")
    @Operation(summary = "立即运行自动化任务", description = "手动触发一次;上一次还没跑完时返回 20056")
    @ApiOperationLog(description = "立即运行自动化任务")
    public Response<AutomationRunVO> run(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.run(req.getId()));
    }

    /**
     * 校验触发条件 —— C-9。
     *
     * @param req 入参(触发条件)
     * @return 未来 3 次触发时间(UTC)
     */
    @PostMapping("/validate-trigger")
    @Operation(summary = "校验触发条件", description = "返回未来 3 次触发时间;表达式非法返回 20054")
    @ApiOperationLog(description = "校验自动化触发条件")
    public Response<ValidateTriggerResultVO> validateTrigger(
            @RequestBody @Valid AutomationValidateTriggerReqVO req) {
        return Response.success(automationService.validateTrigger(req.getTrigger()));
    }

    /**
     * 运行历史 —— C-10。
     *
     * @param req 入参(自动化 ID + 分页)
     * @return 一页运行记录
     */
    @PostMapping("/runs/list")
    @Operation(summary = "自动化运行历史", description = "按时间倒序分页查运行记录")
    @ApiOperationLog(description = "查询自动化运行历史")
    public PageResponse<AutomationRunVO> listRuns(@RequestBody @Valid AutomationRunsListReqVO req) {
        return automationService.listRuns(req);
    }

    /**
     * 取消一次运行 —— C-11。
     *
     * @param req 入参(运行记录 ID)
     * @return 取消后的运行记录
     */
    @PostMapping("/run/cancel")
    @Operation(summary = "取消一次运行", description = "排队中/等审批的直接置为 cancelled;运行中的置取消标记")
    @ApiOperationLog(description = "取消自动化运行")
    public Response<AutomationRunVO> cancelRun(@RequestBody @Valid AutomationRunCancelReqVO req) {
        return Response.success(automationService.cancelRun(req.getRunId()));
    }

    /**
     * 授权列表 —— C-12。
     *
     * @param req 入参(自动化 ID)
     * @return 授权列表
     */
    @PostMapping("/grant/list")
    @Operation(summary = "自动化授权列表", description = "列出该自动化已有的授权记录")
    @ApiOperationLog(description = "查询自动化授权列表")
    public Response<List<AutomationGrantVO>> listGrants(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.listGrants(req.getId()));
    }

    /**
     * 新建授权 —— C-13。
     *
     * @param req 入参(自动化 ID + promptId)
     * @return 建好的授权
     */
    @PostMapping("/grant/create")
    @Operation(summary = "新增自动化授权", description = "放行某个 prompt;会同时把等审批的运行推上队列")
    @ApiOperationLog(description = "新增自动化授权")
    public Response<AutomationGrantVO> createGrant(@RequestBody @Valid AutomationGrantCreateReqVO req) {
        return Response.success(automationService.createGrant(req.getId(), req.getPromptId()));
    }

    /**
     * 撤销授权 —— C-14。
     *
     * @param req 入参(授权 ID)
     * @return true = 撤销了
     */
    @PostMapping("/grant/delete")
    @Operation(summary = "撤销自动化授权", description = "软删授权;记录不存在返回 20059")
    @ApiOperationLog(description = "撤销自动化授权")
    public Response<Boolean> deleteGrant(@RequestBody @Valid AutomationGrantDeleteReqVO req) {
        return Response.success(automationService.deleteGrant(req.getGrantId()));
    }
}
