package com.smartqa.chat.support;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 本模块<b>所有对外端点的「必须登录」闸门</b>。
 *
 * <p>⚠️ <b>为什么用拦截器而不是逐个 Controller 方法写 {@code requireUserId()}</b>:
 * chat 有 18 个对外端点(ChatClient 5 / Mcp 2 / ManualMemory 5 / StructuredOutput 4 /
 * CustomerChat 2),逐个写一遍<b>必然漏</b> —— 漏掉的那个就是没鉴权的入口。
 * 拦截器是「一次声明,全覆盖」,新增端点自动继承。
 *
 * <p>⚠️ <b>它和 {@code JwtAuthFilter} 的分工</b>:
 * <ul>
 *   <li>{@code JwtAuthFilter} 负责<b>解析 token</b>(填 {@link AuthContext}),并在
 *       {@code enforced} 模式下拦无 token 的请求;</li>
 *   <li>本拦截器负责<b>业务层兜底</b>:没身份就不许进业务代码 ——
 *       <b>与模式无关</b>(shadow 下也拦),见 {@code docs/AUTH-WIRING-GUIDE.md} §0.1。</li>
 * </ul>
 * 两层都在不是重复:过滤器那层管「token 有效性」,这层管「这个端点要不要身份」。
 *
 * <p>⚠️ <b>它不影响 {@code ChatCompletionController} 抓原始 {@code Authorization} 头</b>:
 * 闸门只判断「有没有身份」,放行之后业务代码照样在请求线程上读 header。
 *
 * <p>⚠️ <b>放行名单读的是公共配置</b>({@code smartqa.auth.permit-paths})——
 * 要加免登录路径找 be-auth 改 {@code application-common.yml},别在这里私开洞。
 */
@Component
public class AuthRequiredInterceptor implements HandlerInterceptor {

    private final AuthProperties authProperties;

    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public AuthRequiredInterceptor(AuthProperties authProperties) {
        this.authProperties = authProperties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (isPermitted(request)) {
            return true;
        }
        // 没登录 → 抛 AUTH_REQUIRED(20090 / 401),由 ApiExceptionHandler 统一转成响应
        AuthContext.requireUserId();
        return true;
    }

    /**
     * 这个路径是不是公共配置里声明的「免登录」路径。
     *
     * <p>⚠️ <b>要按 context path 剥掉再比</b>:部署在子路径下时
     * {@code getRequestURI()} 带着前缀,而 {@code permit-paths} 写的是应用内的路径。
     */
    private boolean isPermitted(HttpServletRequest request) {
        String path = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        for (String pattern : authProperties.getPermitPaths()) {
            if (pathMatcher.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }
}
