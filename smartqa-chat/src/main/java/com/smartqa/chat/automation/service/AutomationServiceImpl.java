package com.smartqa.chat.automation.service;

import com.smartqa.chat.domain.dos.AiAutomationDO;
import com.smartqa.chat.domain.dos.AiAutomationGrantDO;
import com.smartqa.chat.domain.dos.AiAutomationRunDO;
import com.smartqa.chat.domain.mapper.AiAutomationGrantMapper;
import com.smartqa.chat.domain.mapper.AiAutomationMapper;
import com.smartqa.chat.domain.mapper.AiAutomationRunMapper;
import com.smartqa.chat.model.vo.automation.*;
import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import com.smartqa.common.utils.PageResponse;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * 自动化任务服务实现 —— 契约 §6.3 的 C-1 … C-14。
 *
 * <p>⚠️ <b>错误码一律走 {@code ResponseCodeEnum} 的 20050-20059 段</b>,
 * 不用通用码 —— 前端要靠这些码区分「名字重复」「cron 写错了」「正在跑不能删」。
 *
 * <p>⚠️ <b>参数校验放在 service 层,不用 {@code @NotBlank}</b>:
 * 「名称为空」有专门的码 20051,用 Bean Validation 拦的话前端拿到的是通用校验错误。
 */
@Service
public class AutomationServiceImpl implements AutomationService {

    /**
     * 默认会话模式:每次运行开一个会话
     */
    private static final String SESSION_MODE_PER_RUN = "per_run";

    /**
     * 默认错过策略:跳过
     */
    private static final String MISFIRE_SKIP = "skip";

    /**
     * 默认重叠策略:跳过
     */
    private static final String OVERLAP_SKIP = "skip";

    /**
     * 默认权限档位:只读
     */
    private static final String ACCESS_READ_ONLY = "read_only";

    /**
     * 默认审批超时(分钟)
     */
    private static final int DEFAULT_APPROVAL_TIMEOUT = 30;

    /**
     * 校验一个枚举字段 —— 非法值直接拒。
     *
     * <p>⚠️ 错误码用通用的 {@code 10001}:自动化段 20050-20059 已经占满,
     * 要新码得先找 api-architect 挪段,不许硬塞。message 里带上合法取值,前端可以直接展示。
     *
     * @param value   待校验的值(空 / null 表示没传,交给调用方走默认值)
     * @param allowed 合法取值(取自 {@link AutomationOptions})
     * @param label   字段中文名,拼进错误 message
     * @return 合法时返回原值;没传时返回 null;非法时抛业务异常
     */
    private String validated(String value, java.util.List<java.util.Map<String, String>> allowed, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String ok = AutomationOptions.validate(value, allowed);
        if (ok == null) {
            throw notFound(label + "只能是 " + AutomationOptions.describe(allowed),
                    ResponseCodeEnum.PARAM_NOT_VALID);
        }
        return ok;
    }

    /**
     * code 前缀 —— 机器可读编码(UUID 去横线)
     */
    private static final String CODE_PREFIX = "auto_";

    private final AiAutomationMapper automationMapper;

    private final AiAutomationRunMapper runMapper;

    private final AiAutomationGrantMapper grantMapper;

    private final AutomationTriggerService triggerService;

    private final AutomationRunService runService;

    public AutomationServiceImpl(AiAutomationMapper automationMapper, AiAutomationRunMapper runMapper,
                                 AiAutomationGrantMapper grantMapper,
                                 AutomationTriggerService triggerService,
                                 AutomationRunService runService) {
        this.automationMapper = automationMapper;
        this.runMapper = runMapper;
        this.grantMapper = grantMapper;
        this.triggerService = triggerService;
        this.runService = runService;
    }

    /**
     * 造一个业务异常 —— 注意 {@code BizException} <b>没有</b> {@code (枚举, 文案)} 那个构造器,
     * 动态文案只能走 {@code (String, String)}。
     *
     * <p>⚠️ <b>detail 跟错误码自带的文案一样时不要再拼一遍</b> ——
     * 不然前端会看到「自动化任务不存在:自动化任务不存在」这种叠罗汉。
     */
    private static BizException notFound(String detail, ResponseCodeEnum code) {
        String message = (detail == null || detail.isBlank() || detail.equals(code.getErrorMessage()))
                ? code.getErrorMessage()
                : code.getErrorMessage() + ":" + detail;
        return new BizException(code.getErrorCode(), message);
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String blankToNull(String value) {
        String t = trim(value);
        return t.isEmpty() ? null : t;
    }

    private static String defaultIfBlank(String value, String fallback) {
        String t = trim(value);
        return t.isEmpty() ? fallback : t;
    }

    /**
     * 校验运行限制 —— 负数直接拒。
     *
     * <p>⚠️ <b>负数不能静默当「不限」</b>:执行链路按 {@code > 0} 判「有没有设上限」,
     * 传 {@code -5} 会被当成没设 —— 用户以为配了 5 分钟,实际是没上限。
     */
    private static void validateLimits(AutomationLimitsVO limits) {
        if (limits == null || limits.getMaxDurationMinutes() == null) {
            return;
        }
        if (limits.getMaxDurationMinutes() < 0) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(),
                    "limits.maxDurationMinutes 不能是负数(不限制就别传)");
        }
    }

    /**
     * 便捷方法:把限制对象转成 JSON(给 mapper 用)。
     *
     * @param limits 限制
     * @return JSON 文本
     */
    static String limitsJson(AutomationLimitsVO limits) {
        return limits == null ? null : limits.toJson();
    }

    @Override
    public PageResponse<AutomationVO> list(AutomationListReqVO req) {
        int current = req.currentOrDefault();
        int size = req.sizeOrDefault();
        // ⚠️ offset 用 long:页码无上限,(current-1)*size 在 int 里会溢出成负数
        long offset = (long) (current - 1) * size;
        Boolean enabled = req.getEnabled();
        String keyword = blankToNull(req.getKeyword());

        Long owner = AuthContext.requireUserIdAsLong();
        List<AiAutomationDO> rows = automationMapper.listPage(enabled, keyword, owner, size, offset);
        long total = automationMapper.countList(enabled, keyword, owner);
        return PageResponse.of(AutomationVO.from(rows), total, current, size);
    }

    @Override
    public AutomationVO detail(String id) {
        return AutomationVO.from(require(id));
    }

    @Override
    public AutomationVO create(AutomationCreateReqVO req) {
        String name = trim(req.getName());
        if (name.isEmpty()) {
            throw notFound("自动化任务名称不能为空", ResponseCodeEnum.AUTOMATION_NAME_EMPTY);
        }
        String instruction = trim(req.getInstruction());
        if (instruction.isEmpty()) {
            throw notFound("自动化任务的指令不能为空", ResponseCodeEnum.AUTOMATION_INSTRUCTION_EMPTY);
        }
        // ⚠️ 触发条件先校验:cron 写错了要在落库之前就拒掉,不能让调度器拿着脏数据炸
        triggerService.validate(req.getTrigger());
        triggerService.checkInterval(req.getTrigger());
        validateLimits(req.getLimits());
        if (automationMapper.countByName(name, null) > 0) {
            throw notFound("已经有同名的自动化任务了", ResponseCodeEnum.AUTOMATION_NAME_DUPLICATED);
        }

        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        AiAutomationDO row = AiAutomationDO.builder()
                .id(id)
                .code(CODE_PREFIX + id.replace("-", ""))
                .name(name)
                .description(blankToNull(req.getDescription()))
                .enabled(true)
                .modelId(blankToNull(req.getModelId()))
                .instruction(instruction)
                .trigger(req.getTrigger() == null ? null : req.getTrigger().toJson())
                .sessionMode(defaultIfBlank(validated(req.getSessionMode(), AutomationOptions.SESSION_MODES,
                        "会话模式"), SESSION_MODE_PER_RUN))
                .carryLastResult(Boolean.TRUE.equals(req.getCarryLastResult()))
                .misfirePolicy(defaultIfBlank(validated(req.getMisfirePolicy(), AutomationOptions.MISFIRE_POLICIES,
                        "错过策略"), MISFIRE_SKIP))
                .overlapPolicy(defaultIfBlank(validated(req.getOverlapPolicy(), AutomationOptions.OVERLAP_POLICIES,
                        "重叠策略"), OVERLAP_SKIP))
                .accessLevel(defaultIfBlank(validated(req.getAccessLevel(), AutomationOptions.ACCESS_LEVELS,
                        "权限档位"), ACCESS_READ_ONLY))
                .approvalTimeoutMinutes(req.getApprovalTimeoutMinutes() == null
                        ? DEFAULT_APPROVAL_TIMEOUT : req.getApprovalTimeoutMinutes())
                .limits(req.getLimits() == null ? null : req.getLimits().toJson())
                .notifyOnSuccess(Boolean.TRUE.equals(req.getNotifyOnSuccess()))
                .nextRunAt(triggerService.nextRunAt(req.getTrigger(), now))
                .lastRunStatus("")
                .consecutiveFailures(0)
                .ownerUserId(AuthContext.requireUserIdAsLong())
                .deleted(false)
                .build();
        automationMapper.insertRow(row);
        return AutomationVO.from(automationMapper.selectAlive(id));
    }

    @Override
    public AutomationVO update(AutomationUpdateReqVO req) {
        AiAutomationDO current = require(req.getId());

        if (req.getName() != null) {
            String name = trim(req.getName());
            if (name.isEmpty()) {
                throw notFound("自动化任务名称不能为空", ResponseCodeEnum.AUTOMATION_NAME_EMPTY);
            }
            if (automationMapper.countByName(name, current.getId()) > 0) {
                throw notFound("已经有同名的自动化任务了", ResponseCodeEnum.AUTOMATION_NAME_DUPLICATED);
            }
        }
        if (req.getInstruction() != null && trim(req.getInstruction()).isEmpty()) {
            throw notFound("自动化任务的指令不能为空", ResponseCodeEnum.AUTOMATION_INSTRUCTION_EMPTY);
        }
        if (req.getTrigger() != null) {
            triggerService.validate(req.getTrigger());
            triggerService.checkInterval(req.getTrigger());
        }
        validateLimits(req.getLimits());

        // ⚠️ 只把「这次真传了的字段」填进去 —— 没传的保持 null,
        //    mapper 那边的 COALESCE 语义就是「没带的保持原值」
        AiAutomationDO patch = AiAutomationDO.builder()
                .id(current.getId())
                .name(req.getName() == null ? null : trim(req.getName()))
                .description(req.getDescription() == null ? null : trim(req.getDescription()))
                .modelId(req.getModelId() == null ? null : trim(req.getModelId()))
                .instruction(req.getInstruction() == null ? null : trim(req.getInstruction()))
                .trigger(req.getTrigger() == null ? null : req.getTrigger().toJson())
                .sessionMode(req.getSessionMode() == null ? null
                        : validated(req.getSessionMode(), AutomationOptions.SESSION_MODES, "会话模式"))
                .carryLastResult(req.getCarryLastResult())
                .misfirePolicy(req.getMisfirePolicy() == null ? null
                        : validated(req.getMisfirePolicy(), AutomationOptions.MISFIRE_POLICIES, "错过策略"))
                .overlapPolicy(req.getOverlapPolicy() == null ? null
                        : validated(req.getOverlapPolicy(), AutomationOptions.OVERLAP_POLICIES, "重叠策略"))
                .accessLevel(req.getAccessLevel() == null ? null
                        : validated(req.getAccessLevel(), AutomationOptions.ACCESS_LEVELS, "权限档位"))
                .approvalTimeoutMinutes(req.getApprovalTimeoutMinutes())
                .limits(req.getLimits() == null ? null : req.getLimits().toJson())
                .notifyOnSuccess(req.getNotifyOnSuccess())
                .build();
        automationMapper.updatePartial(patch);

        // ⚠️ 触发条件改了 → 下次触发时间要重算(不然还是按老 cron 排期)
        if (req.getTrigger() != null) {
            Instant next = triggerService.nextRunAt(req.getTrigger(), Instant.now());
            automationMapper.updateSchedule(current.getId(), next);
        }
        return AutomationVO.from(automationMapper.selectAlive(current.getId()));
    }

    @Override
    public boolean delete(String id) {
        AiAutomationDO current = require(id);
        if (runService.activeRun(current.getId()) != null) {
            throw notFound("运行中的自动化不能删除，请先暂停", ResponseCodeEnum.AUTOMATION_CANT_DELETE);
        }
        automationMapper.softDelete(current.getId());
        return true;
    }

    @Override
    public AutomationVO pause(String id) {
        AiAutomationDO current = require(id);
        automationMapper.setEnabled(current.getId(), false, "已手动暂停");
        return AutomationVO.from(automationMapper.selectAlive(current.getId()));
    }

    @Override
    public AutomationVO resume(String id) {
        AiAutomationDO current = require(id);
        automationMapper.setEnabled(current.getId(), true, null);
        // ⚠️ 恢复时重新从现在排期 —— 暂停期间错过的那些不补跑(契约 C-7)
        AiAutomationDO fresh = automationMapper.selectAlive(current.getId());
        Instant next = triggerService.nextRunAt(
                AutomationTriggerVO.fromJson(fresh.getTrigger()), Instant.now());
        automationMapper.updateSchedule(current.getId(), next);
        return AutomationVO.from(automationMapper.selectAlive(current.getId()));
    }

    @Override
    public AutomationRunVO run(String id) {
        AiAutomationDO current = require(id);
        if (runService.activeRun(current.getId()) != null) {
            throw notFound("上一个任务还没跑完，请等它结束", ResponseCodeEnum.AUTOMATION_ALREADY_RUNNING);
        }
        AiAutomationRunDO run = runService.createRun(current, AutomationRunService.TRIGGER_MANUAL, Instant.now());
        if (run == null) {
            throw notFound("上一个任务还没跑完，请等它结束", ResponseCodeEnum.AUTOMATION_ALREADY_RUNNING);
        }
        runService.executeAsync(current, run);
        return AutomationRunVO.from(runMapper.selectAlive(run.getId()));
    }

    @Override
    public ValidateTriggerResultVO validateTrigger(AutomationTriggerVO trigger) {
        return ValidateTriggerResultVO.builder()
                .nextRuns(triggerService.nextRuns(trigger, AutomationTriggerService.DEFAULT_NEXT_RUNS))
                .build();
    }

    // ─────────────────── 内部 ───────────────────

    @Override
    public PageResponse<AutomationRunVO> listRuns(AutomationRunsListReqVO req) {
        AiAutomationDO current = require(req.getId());
        int current0 = req.currentOrDefault();
        int size = req.sizeOrDefault();
        long offset = (long) (current0 - 1) * size;

        List<AiAutomationRunDO> rows = runMapper.listByAutomation(current.getId(), size, offset);
        long total = runMapper.countByAutomation(current.getId());
        return PageResponse.of(AutomationRunVO.from(rows), total, current0, size);
    }

    @Override
    public AutomationRunVO cancelRun(String runId) {
        AiAutomationRunDO run = runMapper.selectAlive(runId);
        if (run == null) {
            throw notFound("运行记录不存在", ResponseCodeEnum.AUTOMATION_RUN_NOT_FOUND);
        }
        require(run.getAutomationId());
        return AutomationRunVO.from(runService.cancel(run));
    }

    @Override
    public List<AutomationGrantVO> listGrants(String automationId) {
        AiAutomationDO current = require(automationId);
        return AutomationGrantVO.from(grantMapper.listByAutomation(current.getId()));
    }

    @Override
    public AutomationGrantVO createGrant(String automationId, String promptId) {
        AiAutomationDO current = require(automationId);
        String prompt = trim(promptId);
        if (prompt.isEmpty()) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(), "promptId 不能为空");
        }
        // ⚠️ promptId 必须是本自动化下某次「正在等放行」的运行在等的那一个。
        //    不校验的话,随便填一个字符串就能建出一条 grant,而 execute() 见到 grant 就放行 ——
        //    等于一条乱填的 grant 永久免掉该自动化的人工审批。
        if (!runService.isAwaitingPrompt(current.getId(), prompt)) {
            throw new BizException(ResponseCodeEnum.PARAM_NOT_VALID.getErrorCode(),
                    "promptId 不是本自动化正在等待放行的运行(从 /runs/list 的 pendingPromptId 取)");
        }
        // ⚠️ 同一个自动化下 grant_key 唯一 —— 授权键就用 promptId
        AiAutomationGrantDO existing = grantMapper.selectByKey(current.getId(), prompt);
        if (existing != null) {
            return AutomationGrantVO.from(existing);
        }
        AiAutomationGrantDO row = AiAutomationGrantDO.builder()
                .id(UUID.randomUUID().toString())
                .automationId(current.getId())
                .grantKey(prompt)
                .label(prompt)
                .risk(null)
                .promptId(prompt)
                .deleted(false)
                .build();
        grantMapper.insertRow(row);
        // ⚠️ 只放行 promptId 对得上的那一次运行,不是该自动化的全部等审批运行
        runService.releaseAwaiting(current.getId(), prompt);
        return AutomationGrantVO.from(grantMapper.selectAlive(row.getId()));
    }

    @Override
    public boolean deleteGrant(String grantId) {
        AiAutomationGrantDO grant = grantMapper.selectAlive(grantId);
        if (grant == null) {
            throw notFound("授权记录不存在", ResponseCodeEnum.AUTOMATION_GRANT_NOT_FOUND);
        }
        // ⚠️ 授权记录本身没有 owner,归属跟着它所属的自动化走
        require(grant.getAutomationId());
        grantMapper.softDelete(grant.getId());
        return true;
    }

    /**
     * 取一条自动化 —— 不存在就抛 20050。
     *
     * @param id 自动化 ID
     * @return 自动化任务
     */
    private AiAutomationDO require(String id) {
        String key = trim(id);
        AiAutomationDO row = key.isEmpty() ? null : automationMapper.selectAlive(key);
        if (row == null) {
            throw notFound("自动化任务不存在", ResponseCodeEnum.AUTOMATION_NOT_FOUND);
        }
        // ⚠️ 先查资源再比 owner(顺序反了有 TOCTOU)。
        //    owner 为 NULL 的历史行在这里一律 403 —— 它不属于任何人,谁也不能改。
        AuthContext.requireOwner(row.getOwnerUserId() == null ? null : String.valueOf(row.getOwnerUserId()));
        return row;
    }
}
