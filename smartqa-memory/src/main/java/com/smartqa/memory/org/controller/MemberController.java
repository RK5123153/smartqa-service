package com.smartqa.memory.org.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.PageResponse;
import com.smartqa.common.utils.Response;
import com.smartqa.memory.model.vo.org.*;
import com.smartqa.memory.org.service.MemberService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 空间成员控制器 —— {@code /v1/members/**}(契约 E-3 … E-7)。
 *
 * <p>网关 route {@code v1-memory} → {@code lb://smartqa-memory};旧前缀由网关的 legacy
 * 别名改写进来。
 *
 * <p>⚠️ <b>别把本域挂到 {@code /admin/**}</b> —— 网关的 {@code block-admin} route 现在对
 * {@code /admin/**} 和 {@code /v1/admins/**} 一律 403(见 docs/api/API-UNIFICATION.md §7.3)。
 */
@RestController
@RequestMapping("/v1/members")
@Tag(name = "成员", description = "/v1/members/** —— 空间成员的列表、邀请、改角色、移除、退出")
public class MemberController {

    private final MemberService memberService;

    public MemberController(MemberService memberService) {
        this.memberService = memberService;
    }

    /**
     * 空间成员列表(E-3)—— 可按 email / 用户名模糊匹配。
     */
    @PostMapping("/list")
    @Operation(summary = "空间成员列表", description = "分页列当前空间的成员;q 模糊匹配邮箱和用户名")
    @ApiOperationLog(description = "空间成员列表")
    public PageResponse<TenantMemberVO> list(@RequestBody @Valid MemberListReqVO req) {
        return memberService.list(req);
    }

    /**
     * 邀请成员(E-4)—— 已经在空间里报 20066。
     */
    @PostMapping("/invite")
    @Operation(summary = "邀请空间成员", description = "按邮箱邀请;已经在空间里报 20066,角色非法报 20068")
    @ApiOperationLog(description = "邀请空间成员")
    public Response<TenantMemberVO> invite(@RequestBody @Valid MemberInviteReqVO req) {
        return Response.success(memberService.invite(req));
    }

    /**
     * 改成员角色(E-5)—— 降级最后一个 admin 报 20067。
     */
    @PostMapping("/update-role")
    @Operation(summary = "改空间成员角色", description = "改成员角色(admin/editor/viewer);降级最后一个 admin 报 20067")
    @ApiOperationLog(description = "改空间成员角色")
    public Response<Boolean> updateRole(@RequestBody @Valid MemberRoleReqVO req) {
        return Response.success(memberService.updateRole(req));
    }

    /**
     * 移除成员(E-6)—— 移除最后一个 admin 报 20067。
     */
    @PostMapping("/delete")
    @Operation(summary = "移除空间成员", description = "把成员移出空间;成员不存在报 20065,移除最后一个 admin 报 20067")
    @ApiOperationLog(description = "移除空间成员")
    public Response<Boolean> delete(@RequestBody @Valid MemberIdReqVO req) {
        return Response.success(memberService.delete(req));
    }

    /**
     * 本人退出空间(E-7)—— 最后一个 admin 不能退(20067)。
     */
    @PostMapping("/leave")
    @Operation(summary = "退出空间", description = "退出当前空间;最后一个 admin 退出会报 20067")
    @ApiOperationLog(description = "退出空间")
    public Response<Boolean> leave(@RequestBody @Valid MemberIdReqVO req) {
        return Response.success(memberService.leave(req));
    }
}
