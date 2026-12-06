package com.smartqa.memory.org.controller;

import com.smartqa.common.aspect.ApiOperationLog;
import com.smartqa.common.utils.CursorResponse;
import com.smartqa.memory.model.vo.org.AuditListReqVO;
import com.smartqa.memory.model.vo.org.AuditLogVO;
import com.smartqa.memory.org.service.AuditLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 审计日志控制器 —— {@code /v1/audit-logs/**}(契约 E-12)。
 *
 * <p>⚠️ <b>游标分页,不是页码分页</b>:响应是 {@link CursorResponse},顶层给
 * {@code size} / {@code hasMore} / {@code nextCursor},{@code nextCursor=0} 表示没有更老的行。
 */
@RestController
@RequestMapping("/v1/audit-logs")
@Tag(name = "审计日志", description = "/v1/audit-logs/** —— 审计日志的游标分页查询")
public class AuditLogController {

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    /**
     * 审计日志列表(E-12)。
     *
     * <p>过滤条件:{@code action}(精确)、{@code outcome}(精确)、{@code actor}(精确)、{@code tenantId}。
     */
    @PostMapping("/list")
    @Operation(summary = "审计日志列表",
            description = "游标分页列审计日志(afterId 取更老的行);nextCursor 为 0 表示没有更老的行了")
    @ApiOperationLog(description = "审计日志列表")
    public CursorResponse<AuditLogVO> list(@RequestBody @Valid AuditListReqVO req) {
        return auditLogService.list(req);
    }
}
