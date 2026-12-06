package com.smartqa.auth.model.vo;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 登录入参。
 *
 * <p>⚠️ 这个类的字段名会原样出现在日志里 —— 所以登录 / 改密接口<b>不许</b>加
 * {@code @ApiOperationLog}(那个切面会打印完整入参 = 明文密码进日志)。
 */
@Data
public class LoginReqVO {

    /** 登录名(大小写不敏感) */
    @NotBlank(message = "用户名不能为空")
    private String username;

    /** 明文密码(只在请求体里出现一次,服务端立刻换成 BCrypt 校验) */
    @NotBlank(message = "密码不能为空")
    private String password;
}
