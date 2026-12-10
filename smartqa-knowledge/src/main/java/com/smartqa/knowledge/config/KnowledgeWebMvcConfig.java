package com.smartqa.knowledge.config;

import com.smartqa.knowledge.support.AuthRequiredInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层配置 —— 把「必须登录」的闸门挂上。
 *
 * <p>⚠️ <b>为什么挂在 {@code /**} 上</b>:本模块<b>所有</b>对外端点都要身份
 * (见 {@code docs/api/AUTH-WIRING-GUIDE.md} §4:除登录接口 / {@code /internal/**} /
 * actuator 外一律要登录)。逐个 Controller 方法写 {@code requireUserId()} 必然漏,
 * 漏掉的那个就是没鉴权的入口 —— 所以用拦截器一次覆盖。
 *
 * <p>⚠️ <b>放行名单不在这里配</b>:统一读公共配置 {@code smartqa.auth.permit-paths},
 * 要加免登录路径找 be-auth 改 {@code application-common.yml}。
 */
@Configuration
public class KnowledgeWebMvcConfig implements WebMvcConfigurer {

    private final AuthRequiredInterceptor authRequiredInterceptor;

    public KnowledgeWebMvcConfig(AuthRequiredInterceptor authRequiredInterceptor) {
        this.authRequiredInterceptor = authRequiredInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authRequiredInterceptor).addPathPatterns("/**");
    }
}
