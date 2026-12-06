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
 * <p>⚠️ <b>网关 {@code /v1/automations/**} → {@code lb://smartqa-chat}</b>,{@code /api} 前缀由
 * {@code RewritePath} 剥掉;旧前缀由网关的 {@code legacy-v13-automation} 别名兜底一个周期。
 *
 * <p>⚠️ <b>失败不走信封</b>:业务错误抛 {@code BizException} 由全局 advice 转形状,这里不自己拼错误体。
 */
@RestController
@RequestMapping("/v1/automations")
@Tag(name = "自动化 · 定时任务", description = "/v1/automations/** —— 自动化任务的增删改查 / 启停 / 立即运行 / 运行历史 / 授权")
public class AutomationController {

    private final AutomationService automationService;

    public AutomationController(AutomationService automationService) {
        this.automationService = automationService;
    }

    /**
     * 枚举取值域 —— 给前端渲染下拉用,四个枚举字段的合法值都在这里。
     *
     * @return {@code {sessionModes, misfirePolicies, overlapPolicies, accessLevels}},每项是 {@code {value, label}}
     */
    @GetMapping("/options")
    @Operation(summary = "枚举取值域", description = "自动化任务四个枚举字段的合法取值(带中文 label),供前端渲染下拉")
    @ApiOperationLog(description = "自动化枚举取值域")
    public Response<Map<String, Object>> options() {
        return Response.success(AutomationOptions.asMap());
    }

    /** C-1 */
    @PostMapping("/list")
    @Operation(summary = "自动化任务列表", description = "按启用状态和关键词分页查询自动化任务")
    public PageResponse<AutomationVO> list(@RequestBody @Valid AutomationListReqVO req) {
        return automationService.list(req);
    }

    /** C-2 */
    @PostMapping("/detail")
    @Operation(summary = "自动化任务详情", description = "按 ID 查一条自动化任务")
    @ApiOperationLog(description = "查询自动化任务详情")
    public Response<AutomationVO> detail(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.detail(req.getId()));
    }

    /** C-3 */
    @PostMapping("/create")
    @Operation(summary = "新建自动化任务", description = "cron 表达式非法会返回 20054")
    @ApiOperationLog(description = "新建自动化任务")
    public Response<AutomationVO> create(@RequestBody @Valid AutomationCreateReqVO req) {
        return Response.success(automationService.create(req));
    }

    /** C-4 */
    @PostMapping("/update")
    @Operation(summary = "编辑自动化任务", description = "局部更新:没传的字段保持原值")
    @ApiOperationLog(description = "编辑自动化任务")
    public Response<AutomationVO> update(@RequestBody @Valid AutomationUpdateReqVO req) {
        return Response.success(automationService.update(req));
    }

    /** C-5 */
    @PostMapping("/delete")
    @Operation(summary = "删除自动化任务", description = "有运行中的任务时返回 20057")
    @ApiOperationLog(description = "删除自动化任务")
    public Response<Boolean> delete(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.delete(req.getId()));
    }

    /** C-6 */
    @PostMapping("/pause")
    @Operation(summary = "暂停自动化任务", description = "暂停后不再按计划触发")
    @ApiOperationLog(description = "暂停自动化任务")
    public Response<AutomationVO> pause(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.pause(req.getId()));
    }

    /** C-7 —— 重新从现在排期,暂停期间错过的运行不补跑。 */
    @PostMapping("/resume")
    @Operation(summary = "恢复自动化任务", description = "重新从现在排期,暂停期间错过的运行不补跑")
    @ApiOperationLog(description = "恢复自动化任务")
    public Response<AutomationVO> resume(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.resume(req.getId()));
    }

    /** C-8 */
    @PostMapping("/run")
    @Operation(summary = "立即运行自动化任务", description = "手动触发一次;上一次还没跑完时返回 20056")
    @ApiOperationLog(description = "立即运行自动化任务")
    public Response<AutomationRunVO> run(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.run(req.getId()));
    }

    /** C-9 */
    @PostMapping("/validate-trigger")
    @Operation(summary = "校验触发条件", description = "返回未来 3 次触发时间;表达式非法返回 20054")
    @ApiOperationLog(description = "校验自动化触发条件")
    public Response<ValidateTriggerResultVO> validateTrigger(
            @RequestBody @Valid AutomationValidateTriggerReqVO req) {
        return Response.success(automationService.validateTrigger(req.getTrigger()));
    }

    /** C-10 */
    @PostMapping("/runs/list")
    @Operation(summary = "自动化运行历史", description = "按时间倒序分页查运行记录")
    @ApiOperationLog(description = "查询自动化运行历史")
    public PageResponse<AutomationRunVO> listRuns(@RequestBody @Valid AutomationRunsListReqVO req) {
        return automationService.listRuns(req);
    }

    /** C-11 */
    @PostMapping("/run/cancel")
    @Operation(summary = "取消一次运行", description = "排队中/等审批的直接置为 cancelled;运行中的置取消标记")
    @ApiOperationLog(description = "取消自动化运行")
    public Response<AutomationRunVO> cancelRun(@RequestBody @Valid AutomationRunCancelReqVO req) {
        return Response.success(automationService.cancelRun(req.getRunId()));
    }

    /** C-12 */
    @PostMapping("/grant/list")
    @Operation(summary = "自动化授权列表", description = "列出该自动化已有的授权记录")
    @ApiOperationLog(description = "查询自动化授权列表")
    public Response<List<AutomationGrantVO>> listGrants(@RequestBody @Valid AutomationIdReqVO req) {
        return Response.success(automationService.listGrants(req.getId()));
    }

    /** C-13 */
    @PostMapping("/grant/create")
    @Operation(summary = "新增自动化授权", description = "放行某个 prompt;会同时把等审批的运行推上队列")
    @ApiOperationLog(description = "新增自动化授权")
    public Response<AutomationGrantVO> createGrant(@RequestBody @Valid AutomationGrantCreateReqVO req) {
        return Response.success(automationService.createGrant(req.getId(), req.getPromptId()));
    }

    /** C-14 */
    @PostMapping("/grant/delete")
    @Operation(summary = "撤销自动化授权", description = "软删授权;记录不存在返回 20059")
    @ApiOperationLog(description = "撤销自动化授权")
    public Response<Boolean> deleteGrant(@RequestBody @Valid AutomationGrantDeleteReqVO req) {
        return Response.success(automationService.deleteGrant(req.getGrantId()));
    }
}
