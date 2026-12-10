package com.smartqa.catalog.support;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.cors.CorsUtils;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 本模块<b>所有对外端点的「必须登录」闸门</b>。
 *
 * <p>⚠️ <b>为什么用拦截器而不是逐个 Controller 方法写 {@code requireUserId()}</b>：
 * 本模块有 80+ 个对外端点，逐个写一遍必然漏 —— 而漏掉的那个就是<b>没鉴权的入口</b>。
 * 拦截器是「一次声明，全覆盖」，新增端点自动继承。
 *
 * <p>⚠️ <b>它和 {@code JwtAuthFilter} 的分工</b>：
 * <ul>
 *   <li>{@code JwtAuthFilter} 负责<b>解析 token</b>（填 {@link AuthContext}），并在
 *       {@code enforced} 模式下拦无 token 的请求；</li>
 *   <li>本拦截器负责<b>业务层兜底</b>：没身份就不许进业务代码 ——
 *       <b>与模式无关</b>（shadow 下也拦），见 {@code docs/api/AUTH-WIRING-GUIDE.md} §0.1。</li>
 * </ul>
 * 两层都在不是重复：过滤器那层管「token 有效性」，这层管「这个端点要不要身份」。
 *
 * <p>⚠️ <b>本模块的表没有 user / owner 列</b>：引擎配置、模型清单、MCP 服务、技能目录、
 * 提示词模板全是<b>系统级资源</b>（全局配置，不是某个人的私有物）——
 * 所以这里只做「必须登录」，<b>不做归属过滤</b>。硬加归属过滤会让所有人都看不到引擎配置和模型列表。
 *
 * <p>⚠️ <b>放行名单读的是公共配置</b>（{@code smartqa.auth.permit-paths}）——
 * 要加免登录路径找 be-auth 改 {@code application-common.yml}，别在这里私开洞。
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
        // ⚠️ CORS 预检必须放行:浏览器不会给 OPTIONS 带 Authorization,拦掉就是 500
        //    (预检链不经过 ApiExceptionHandler,BizException 会冒成 500)。
        //    放行后由 Spring 的 PreFlightHandler 写 CORS 响应头。
        //    ⚠️ 用 CorsUtils.isPreFlightRequest(要求 Origin + Access-Control-Request-Method 都在),
        //    别用裸 "OPTIONS".equals(getMethod()) —— 裸 OPTIONS 不是预检,应该照常走闸门。
        if (CorsUtils.isPreFlightRequest(request)) {
            return true;
        }
        if (isPermitted(request)) {
            return true;
        }
        // 没登录 → 抛 AUTH_REQUIRED(20090 / 401)，由 ApiExceptionHandler 统一转成响应
        AuthContext.requireUserId();
        return true;
    }

    /**
     * 这个路径是不是公共配置里声明的「免登录」路径。
     *
     * <p>⚠️ <b>要按 context path 剥掉再比</b>：部署在子路径下时
     * {@code getRequestURI()} 带着前缀，而 {@code permit-paths} 写的是应用内的路径。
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
