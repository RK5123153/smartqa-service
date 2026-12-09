package com.smartqa.chat.config;

import com.smartqa.chat.support.AuthRequiredInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 把 {@link AuthRequiredInterceptor} 挂上 —— 本模块的端点默认「必须登录」。
 *
 * <p>⚠️ <b>为什么是「默认全挂」而不是按路径挑</b>:本模块的对外端点<b>全是</b>业务端点,
 * 唯一例外是 {@code /internal/**}(服务间内部接口),而它已经在公共配置的
 * {@code smartqa.auth.permit-paths} 里了。挑路径挂 = 以后新增端点容易漏挂,
 * 漏挂的那个就是没鉴权的入口。
 *
 * <p>⚠️ <b>行为变更</b>:挂上之后,本模块 18 个端点对<b>无 token 请求从 200 变 401/20090</b>,
 * 与 shadow / enforced 无关(闸门不看模式,见指南 §0.1)。
 */
@Configuration
public class ChatWebMvcConfig implements WebMvcConfigurer {

    private final AuthRequiredInterceptor authRequiredInterceptor;

    public ChatWebMvcConfig(AuthRequiredInterceptor authRequiredInterceptor) {
        this.authRequiredInterceptor = authRequiredInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authRequiredInterceptor).addPathPatterns("/**");
    }
}
