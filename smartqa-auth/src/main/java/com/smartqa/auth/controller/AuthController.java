package com.smartqa.auth.controller;

import com.smartqa.auth.model.vo.ChangePasswordReqVO;
import com.smartqa.auth.model.vo.LoginReqVO;
import com.smartqa.auth.model.vo.LoginRspVO;
import com.smartqa.auth.model.vo.UserVO;
import com.smartqa.auth.service.AuthService;
import com.smartqa.common.utils.Response;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 鉴权接口 —— {@code /v1/auth/**}。
 *
 * <p>⚠️ <b>网关需要加一条 route</b>:{@code /v1/auth/**} → {@code lb://smartqa-auth}
 * (含 {@code /api} 前缀那一对)。网关不归本模块管,配方见 {@code docs/api/AUTH-WIRING-GUIDE.md}。
 *
 * <p>⚠️ <b>这四个接口都不加 {@code @ApiOperationLog}</b>:那个切面会打印完整入参,
 * 登录 / 改密的入参里是<b>明文密码</b> —— 打进日志等于把密码写进磁盘。
 */
@RestController
@RequestMapping("/v1/auth")
@Tag(name = "鉴权", description = "/v1/auth/** —— 登录 / 当前用户 / 登出 / 改密")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * 登录:用户名 + 密码 → JWT。
     *
     * <p>enforced 模式下这是<b>唯一</b>不需要 token 的业务接口(见 {@code smartqa.auth.permit-paths})。
     */
    @PostMapping("/login")
    @Operation(summary = "登录", description = "用户名 + 密码换 JWT;初始密码没改时 mustChangePassword=true")
    public Response<LoginRspVO> login(@RequestBody @Valid LoginReqVO req) {
        return Response.success(authService.login(req));
    }

    /**
     * 当前用户 —— 身份来自 token(Authorization: Bearer),不认任何自报身份。
     */
    @GetMapping("/me")
    @Operation(summary = "当前用户", description = "按 token 返回当前登录用户信息")
    public Response<UserVO> me() {
        return Response.success(authService.me());
    }

    /**
     * 登出 —— 吊销当前 token。
     */
    @PostMapping("/logout")
    @Operation(summary = "登出", description = "吊销当前 token(Redis 记录,TTL = token 剩余寿命)")
    public Response<Boolean> logout() {
        authService.logout();
        return Response.success(Boolean.TRUE);
    }

    /**
     * 改密 —— 成功后该用户所有旧 token 作废,前端要重新登录。
     */
    @PostMapping("/password")
    @Operation(summary = "修改密码", description = "验原密码 → 换新哈希 → 吊销全部旧 token(需重新登录)")
    public Response<Boolean> changePassword(@RequestBody @Valid ChangePasswordReqVO req) {
        authService.changePassword(req);
        return Response.success(Boolean.TRUE);
    }
}
