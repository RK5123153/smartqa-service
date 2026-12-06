package com.smartqa.memory.org.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.common.utils.Response;
import com.smartqa.memory.model.vo.org.*;
import com.smartqa.memory.org.service.OrganizationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 组织控制器 —— {@code /v13/org/**}(契约 D-1 … D-21、A-14 … A-16)。
 *
 * <p>⚠️ <b>网关前缀 {@code /v13/org/**} → {@code lb://smartqa-memory}</b>
 * (route id {@code org-members},架构师已加好)。前端两种形态都发:带 {@code /api}
 * 前缀和不带 —— 网关的 RewritePath 会把 {@code /api} 剥掉。
 *
 * <p>⚠️ <b>本类不做鉴权</b>:整个后端目前没有鉴权层(没引 Spring Security、没加全局拦截器
 * —— 加上去会破坏既有所有接口)。「操作者是谁」由请求体里的 {@code operatorUserId} 决定。
 */
@RestController
@RequestMapping("/v13/org")
@Tag(name = "组织", description = "/v13/org/** —— 组织、组织成员、加入申请、智能体共享")
public class OrganizationController {

    private final OrganizationService organizationService;

    public OrganizationController(OrganizationService organizationService) {
        this.organizationService = organizationService;
    }

    /**
     * 组织列表(D-1)—— scope: all / mine / shared。
     */
    @PostMapping("/list")
    @Operation(summary = "组织列表",
            description = "按范围(全部/我参与的/共享给我的)+ 关键字分页列组织;分页字段在信封顶层")
    @ApiOperationLog(description = "组织列表")
    public OrganizationPageResponse list(@RequestBody @Valid OrgListReqVO req) {
        return organizationService.list(req);
    }

    /**
     * 组织详情(D-2)。
     */
    @PostMapping("/detail")
    @Operation(summary = "组织详情", description = "按 id 取组织详情;组织不存在报 20060")
    @ApiOperationLog(description = "组织详情")
    public Response<OrganizationVO> detail(@RequestBody @Valid OrgDetailReqVO req) {
        return Response.success(organizationService.detail(req));
    }

    /**
     * 新建组织(D-3)—— 创建者自动成为 admin 成员。
     */
    @PostMapping("/create")
    @Operation(summary = "新建组织", description = "建组织;名字为空报 20061,重名报 20062")
    @ApiOperationLog(description = "新建组织")
    public Response<OrganizationVO> create(@RequestBody @Valid OrgCreateReqVO req) {
        return Response.success(organizationService.create(req));
    }

    /**
     * 更新组织(D-4)—— 只有 admin 能改。
     */
    @PostMapping("/update")
    @Operation(summary = "更新组织", description = "局部更新组织;没传的字段保持原值;权限不足报 20069")
    @ApiOperationLog(description = "更新组织")
    public Response<OrganizationVO> update(@RequestBody @Valid OrgUpdateReqVO req) {
        return Response.success(organizationService.update(req));
    }

    /**
     * 删除组织(D-5)—— 只有 owner 能删,组织下还有别人就删不掉(20063)。
     */
    @PostMapping("/delete")
    @Operation(summary = "删除组织", description = "软删组织;还有别的成员报 20063,不是 owner 报 20069")
    @ApiOperationLog(description = "删除组织")
    public Response<Boolean> delete(@RequestBody @Valid OrgIdReqVO req) {
        return Response.success(organizationService.delete(req));
    }

    /**
     * 重新生成邀请码(D-15)。
     */
    @PostMapping("/invite-code")
    @Operation(summary = "生成邀请码", description = "重新生成组织邀请码(带有效期);只有 admin 能生成")
    @ApiOperationLog(description = "生成组织邀请码")
    public Response<InviteCodeVO> inviteCode(@RequestBody @Valid OrgIdReqVO req) {
        return Response.success(organizationService.generateInviteCode(req));
    }

    /**
     * 邀请码预览(D-14)—— GET,参数走 query。
     */
    @GetMapping("/preview")
    @Operation(summary = "预览邀请码对应的组织", description = "按邀请码预览组织基本信息;邀请码无效或过期报 20064")
    @ApiOperationLog(description = "预览邀请码")
    public Response<OrganizationPreviewVO> preview(
            @RequestParam(value = "inviteCode", required = false) String inviteCode,
            @RequestParam(value = "operatorUserId", required = false) String operatorUserId) {
        OrgPreviewReqVO req = new OrgPreviewReqVO();
        req.setInviteCode(inviteCode);
        req.setOperatorUserId(operatorUserId);
        return Response.success(organizationService.preview(req));
    }

    /**
     * 搜索可加入的组织(D-13)。
     */
    @PostMapping("/search")
    @Operation(summary = "搜索组织", description = "按关键字搜可加入的组织(只搜 searchable=true 的)")
    @ApiOperationLog(description = "搜索组织")
    public PageResponse<SearchableOrganizationVO> search(@RequestBody @Valid OrgSearchReqVO req) {
        return organizationService.search(req);
    }

    /**
     * 组织成员列表(D-6)—— 非成员看不到(20069)。
     */
    @PostMapping("/member/list")
    @Operation(summary = "组织成员列表", description = "分页列组织成员;不是成员报 20069")
    @ApiOperationLog(description = "组织成员列表")
    public PageResponse<OrganizationMemberVO> listMembers(@RequestBody @Valid OrgMemberListReqVO req) {
        return organizationService.listMembers(req);
    }

    /**
     * 邀请成员进组织(D-7)—— 只有 admin 能邀;角色非法报 20068。
     */
    @PostMapping("/member/invite")
    @Operation(summary = "邀请组织成员", description = "把成员加进组织并给角色;已经是成员则更新角色")
    @ApiOperationLog(description = "邀请组织成员")
    public Response<Boolean> inviteMember(@RequestBody @Valid OrgMemberInviteReqVO req) {
        return Response.success(organizationService.inviteMember(req));
    }

    /**
     * 改组织成员角色(D-8)—— 降级最后一个 admin 报 20067。
     */
    @PostMapping("/member/update-role")
    @Operation(summary = "改组织成员角色", description = "改成员角色(admin/editor/viewer);降级最后一个 admin 报 20067")
    @ApiOperationLog(description = "改组织成员角色")
    public Response<Boolean> updateMemberRole(@RequestBody @Valid OrgMemberRoleReqVO req) {
        return Response.success(organizationService.updateMemberRole(req));
    }

    /**
     * 移除组织成员(D-9)—— 移除最后一个 admin 报 20067。
     */
    @PostMapping("/member/delete")
    @Operation(summary = "移除组织成员", description = "把成员移出组织;成员不存在报 20065,移除最后一个 admin 报 20067")
    @ApiOperationLog(description = "移除组织成员")
    public Response<Boolean> deleteMember(@RequestBody @Valid OrgMemberDeleteReqVO req) {
        return Response.success(organizationService.deleteMember(req));
    }

    /**
     * 用邀请码加入组织(D-10)—— 开了「需审批」就只提交申请。
     */
    @PostMapping("/join")
    @Operation(summary = "用邀请码加入组织", description = "凭邀请码加入;邀请码无效/过期报 20064,已是成员报 20066")
    @ApiOperationLog(description = "用邀请码加入组织")
    public Response<OrganizationVO> join(@RequestBody @Valid OrgJoinReqVO req) {
        return Response.success(organizationService.join(req));
    }

    /**
     * 按组织 ID 申请加入(D-11)。
     */
    @PostMapping("/join-by-id")
    @Operation(summary = "按 ID 申请加入组织", description = "按组织 id 申请加入;已是成员报 20066")
    @ApiOperationLog(description = "按 ID 申请加入组织")
    public Response<OrganizationVO> joinById(@RequestBody @Valid OrgJoinByIdReqVO req) {
        return Response.success(organizationService.joinById(req));
    }

    /**
     * 退出组织(D-12)—— 最后一个 admin 不能退(20067)。
     */
    @PostMapping("/leave")
    @Operation(summary = "退出组织", description = "退出组织;最后一个 admin 退出会报 20067")
    @ApiOperationLog(description = "退出组织")
    public Response<Boolean> leave(@RequestBody @Valid OrgIdReqVO req) {
        return Response.success(organizationService.leave(req));
    }

    /**
     * 加入申请列表(D-16)—— 只有 admin 能看。
     */
    @PostMapping("/join-request/list")
    @Operation(summary = "加入申请列表", description = "列组织的加入/升级申请;不是 admin 报 20069")
    @ApiOperationLog(description = "加入申请列表")
    public PageResponse<JoinRequestVO> listJoinRequests(
            @RequestBody @Valid OrgJoinRequestListReqVO req) {
        return organizationService.listJoinRequests(req);
    }

    /**
     * 审批加入申请(D-17)。
     */
    @PostMapping("/join-request/review")
    @Operation(summary = "审批加入申请", description = "通过就把申请人加进成员表,驳回只改状态")
    @ApiOperationLog(description = "审批加入申请")
    public Response<Boolean> reviewJoinRequest(@RequestBody @Valid OrgJoinRequestReviewReqVO req) {
        return Response.success(organizationService.reviewJoinRequest(req));
    }

    /**
     * 申请升级角色(D-18)。
     */
    @PostMapping("/request-upgrade")
    @Operation(summary = "申请升级角色", description = "提交一条角色升级申请(和加入申请共用一张表)")
    @ApiOperationLog(description = "申请升级角色")
    public Response<Boolean> requestUpgrade(@RequestBody @Valid OrgRequestUpgradeReqVO req) {
        return Response.success(organizationService.requestUpgrade(req));
    }

    /**
     * 组织共享的智能体列表(D-20 / A-14,同一个接口)。
     */
    @PostMapping("/agent-share/list")
    @Operation(summary = "组织共享的智能体列表", description = "分页列共享到本组织的智能体")
    @ApiOperationLog(description = "组织共享的智能体列表")
    public PageResponse<AgentShareVO> listAgentShares(@RequestBody @Valid AgentShareListReqVO req) {
        return organizationService.listAgentShares(req);
    }

    /**
     * 把智能体共享到组织(A-15)—— 重复共享报 20038。
     */
    @PostMapping("/agent-share/create")
    @Operation(summary = "共享智能体到组织", description = "把智能体共享到组织;已经共享过报 20038")
    @ApiOperationLog(description = "共享智能体到组织")
    public Response<AgentShareVO> createAgentShare(@RequestBody @Valid AgentShareCreateReqVO req) {
        return Response.success(organizationService.createAgentShare(req));
    }

    /**
     * 取消组织的智能体共享(A-16)—— 共享记录不存在报 20037。
     */
    @PostMapping("/agent-share/delete")
    @Operation(summary = "取消智能体共享", description = "取消组织对某个智能体的共享;记录不存在报 20037")
    @ApiOperationLog(description = "取消智能体共享")
    public Response<Boolean> deleteAgentShare(@RequestBody @Valid AgentShareDeleteReqVO req) {
        return Response.success(organizationService.deleteAgentShare(req));
    }

    /**
     * 搜索可邀请的空间(D-21)。
     */
    @PostMapping("/tenant-search")
    @Operation(summary = "搜索可邀请的空间", description = "按关键字搜空间(带代表用户信息),供定向邀请用")
    @ApiOperationLog(description = "搜索可邀请的空间")
    public Response<List<TenantInviteCandidateVO>> tenantSearch(
            @RequestBody @Valid OrgTenantSearchReqVO req) {
        return Response.success(organizationService.searchTenants(req));
    }
}
