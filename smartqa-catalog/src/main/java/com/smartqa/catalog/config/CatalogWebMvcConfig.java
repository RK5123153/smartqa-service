package com.smartqa.catalog.config;

import com.smartqa.catalog.support.AuthRequiredInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 把 {@link AuthRequiredInterceptor} 挂上 —— 本模块的端点默认「必须登录」。
 *
 * <p>⚠️ <b>为什么是「默认全挂」而不是按路径挑</b>：本模块的端点<b>全是</b>对外端点，
 * 唯一例外是 {@code /internal/**}（服务间内部接口），而它已经在公共配置的
 * {@code smartqa.auth.permit-paths} 里了。挑路径挂 = 以后新增端点容易漏挂，
 * 漏挂的那个就是没鉴权的入口。
 */
@Configuration
public class CatalogWebMvcConfig implements WebMvcConfigurer {

    private final AuthRequiredInterceptor authRequiredInterceptor;

    public CatalogWebMvcConfig(AuthRequiredInterceptor authRequiredInterceptor) {
        this.authRequiredInterceptor = authRequiredInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(authRequiredInterceptor).addPathPatterns("/**");
    }
}
