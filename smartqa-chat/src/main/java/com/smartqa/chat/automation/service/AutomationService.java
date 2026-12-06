package com.smartqa.chat.automation.service;

import com.smartqa.chat.model.vo.automation.*;
import com.smartqa.common.utils.PageResponse;

import java.util.List;

/**
 * 自动化任务服务 —— 契约 §6.3 的 C-1 … C-14。
 */
public interface AutomationService {

    /**
     * 列表(分页)—— C-1。
     *
     * @param req 入参(启用状态过滤 / 关键词 / 分页)
     * @return 一页自动化任务
     */
    PageResponse<AutomationVO> list(AutomationListReqVO req);

    /**
     * 详情 —— C-2。
     *
     * @param id 自动化 ID
     * @return 自动化任务
     */
    AutomationVO detail(String id);

    /**
     * 新建 —— C-3。
     *
     * @param req 入参
     * @return 建好的自动化任务
     */
    AutomationVO create(AutomationCreateReqVO req);

    /**
     * 编辑(没带的字段保持原值)—— C-4。
     *
     * @param req 入参
     * @return 改完的自动化任务
     */
    AutomationVO update(AutomationUpdateReqVO req);

    /**
     * 删除 —— C-5。
     *
     * @param id 自动化 ID
     * @return true = 删掉了
     */
    boolean delete(String id);

    /**
     * 暂停 —— C-6。
     *
     * @param id 自动化 ID
     * @return 暂停后的自动化任务
     */
    AutomationVO pause(String id);

    /**
     * 恢复(重新从现在排期,不补跑错过的)—— C-7。
     *
     * @param id 自动化 ID
     * @return 恢复后的自动化任务
     */
    AutomationVO resume(String id);

    /**
     * 立即运行 —— C-8。
     *
     * @param id 自动化 ID
     * @return 本次运行记录
     */
    AutomationRunVO run(String id);

    /**
     * 校验触发条件(返回未来 3 次触发时间)—— C-9。
     *
     * @param trigger 触发条件
     * @return 未来 3 次触发时间
     */
    ValidateTriggerResultVO validateTrigger(
            com.smartqa.chat.model.vo.automation.AutomationTriggerVO trigger);

    /**
     * 运行历史(分页)—— C-10。
     *
     * @param req 入参(自动化 ID + 分页)
     * @return 一页运行记录
     */
    PageResponse<AutomationRunVO> listRuns(AutomationRunsListReqVO req);

    /**
     * 取消一次运行 —— C-11。
     *
     * @param runId 运行记录 ID
     * @return 取消后的运行记录
     */
    AutomationRunVO cancelRun(String runId);

    /**
     * 授权列表 —— C-12。
     *
     * @param automationId 自动化 ID
     * @return 授权列表
     */
    List<AutomationGrantVO> listGrants(String automationId);

    /**
     * 新建授权 —— C-13。
     *
     * @param automationId 自动化 ID
     * @param promptId     放行的 prompt ID
     * @return 建好的授权
     */
    AutomationGrantVO createGrant(String automationId, String promptId);

    /**
     * 撤销授权 —— C-14。
     *
     * @param grantId 授权 ID
     * @return true = 撤销了
     */
    boolean deleteGrant(String grantId);
}
