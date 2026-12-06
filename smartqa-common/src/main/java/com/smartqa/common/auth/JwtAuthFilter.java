package com.smartqa.common.auth;

import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.utils.JsonUtil;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 鉴权过滤器 —— 解析 {@code Authorization: Bearer <token>},把身份填进 {@link AuthContext};
 * {@code enforced} 模式下没带 / 无效 / 已吊销的 token 直接 401。
 *
 * <p><b>两种模式</b>({@code smartqa.auth.mode}):
 * <ul>
 *   <li>{@code shadow}(默认,迁移期):<b>只解析不拦截</b> —— 带了 token 就填上下文,没带/解析失败照常放行。
 *       这样各模块可以先把「身份从哪来」改成 {@link AuthContext},前端还没带 token 也不会全线 401。</li>
 *   <li>{@code enforced}:除 {@code smartqa.auth.permit-paths} 外一律要求有效 token;
 *       初始密码没改({@code mcp} 声明)时,除 {@code smartqa.auth.password-change-paths} 外一律 403。</li>
 * </ul>
 *
 * <p>⚠️ <b>shadow 是过渡态</b>:接线完成 + 前端带上 token 之后要切 enforced 并<b>删掉 shadow 分支</b>(T23)。
 *
 * <p>⚠️ <b>为什么过滤器自己写 401/403 响应体</b>:过滤器跑在 DispatcherServlet 之前,
 * 那个唯一的 {@code @RestControllerAdvice} 根本接不到。形状<b>照抄</b>
 * {@code ApiExceptionHandler}(timestamp/status/error/message/path + errorCode),前端不用改解析。
 *
 * <p>⚠️ <b>token 只从 {@code Authorization} 头取</b>,不认 query 参数:URL 会进日志、进 Referer、
 * 进浏览器历史 —— token 放 URL 等于公开处刑。前端 SSE 走 {@code fetchEventSource}(能带请求头),不受影响。
 */
@Slf4j
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class JwtAuthFilter extends OncePerRequestFilter {

    /** 认证头 */
    public static final String AUTHORIZATION_HEADER = "Authorization";

    /** Bearer 前缀(大小写不敏感) */
    private static final String BEARER_PREFIX = "bearer ";

    private final AuthProperties properties;

    private final JwtTokenProvider tokenProvider;

    private final TokenRevocationStore revocationStore;

    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public JwtAuthFilter(AuthProperties properties,
                         JwtTokenProvider tokenProvider,
                         TokenRevocationStore revocationStore) {
        this.properties = properties;
        this.tokenProvider = tokenProvider;
        this.revocationStore = revocationStore;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String path = resolvePath(request);
        String token = extractToken(request);

        AuthPrincipal principal = null;
        boolean tokenPresentButBad = false;
        if (token != null && tokenProvider.isEnabled()) {
            Optional<AuthPrincipal> parsed = tokenProvider.parse(token);
            if (parsed.isPresent()) {
                principal = parsed.get();
                try {
                    if (revocationStore.isRevoked(principal)) {
                        // 已登出 / 改密后被吊销
                        principal = null;
                        tokenPresentButBad = true;
                    }
                } catch (TokenRevocationUnavailableException e) {
                    if (properties.isEnforced()) {
                        // ⚠️ enforced 模式下 Redis 不可用:查不到吊销记录 → 拒绝(fail-closed),回 503。
                        //    「查不到就当没吊销」等于登出 / 改密在 Redis 抖动期间完全失效。
                        log.warn("[auth] {} {} -> 503:{}", request.getMethod(), request.getRequestURI(), e.getMessage());
                        reject(request, response, HttpStatus.SERVICE_UNAVAILABLE,
                                ResponseCodeEnum.AUTH_SERVICE_UNAVAILABLE);
                        return;
                    }
                    // shadow:不拦请求,身份照填(token 签名已经校验通过)
                    log.debug("[auth] shadow 模式:吊销存储不可用,按未吊销继续 path={}", path);
                }
            } else {
                tokenPresentButBad = true;
            }
        }

        try {
            if (principal != null) {
                AuthContext.set(principal);
            }

            // CORS 预检请求不带业务头,别把它拦了(拦了浏览器就报「跨域失败」,看不出是鉴权问题)
            if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
                filterChain.doFilter(request, response);
                return;
            }

            if (properties.isEnforced() && !isPermitted(path)) {
                if (token == null) {
                    reject(request, response, HttpStatus.UNAUTHORIZED, ResponseCodeEnum.AUTH_REQUIRED);
                    return;
                }
                if (tokenPresentButBad) {
                    reject(request, response, HttpStatus.UNAUTHORIZED, ResponseCodeEnum.AUTH_TOKEN_INVALID);
                    return;
                }
                if (principal.mustChangePassword() && !matchesAny(properties.getPasswordChangePaths(), path)) {
                    reject(request, response, HttpStatus.FORBIDDEN, ResponseCodeEnum.AUTH_PASSWORD_MUST_CHANGE);
                    return;
                }
            } else if (tokenPresentButBad) {
                // shadow 模式:不拦,但留个 debug,方便排查「前端明明带了 token 为什么身份是空的」
                log.debug("[auth] shadow 模式:token 无效,按匿名放行 path={}", path);
            }

            filterChain.doFilter(request, response);
        } finally {
            // ⚠️ 必须清:Tomcat 线程复用,不清的话下一个请求会带着上一个请求的身份
            AuthContext.clear();
        }
    }

    /** 从 {@code Authorization: Bearer xxx} 取 token;没有就返回 null */
    private String extractToken(HttpServletRequest request) {
        String header = request.getHeader(AUTHORIZATION_HEADER);
        if (header == null || header.length() <= BEARER_PREFIX.length()) {
            return null;
        }
        if (!header.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return null;
        }
        String token = header.substring(BEARER_PREFIX.length()).trim();
        return token.isEmpty() ? null : token;
    }

    /** 请求路径(去掉 context path,Ant 匹配用) */
    private String resolvePath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isEmpty() && uri.startsWith(contextPath)) {
            return uri.substring(contextPath.length());
        }
        return uri;
    }

    private boolean isPermitted(String path) {
        return matchesAny(properties.getPermitPaths(), path);
    }

    private boolean matchesAny(List<String> patterns, String path) {
        if (patterns == null) {
            return false;
        }
        for (String pattern : patterns) {
            if (pattern != null && !pattern.isBlank() && pathMatcher.match(pattern.trim(), path)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 直接写 401/403 —— 形状与 {@code ApiExceptionHandler} 一致
     * ({@code timestamp/status/error/message/path} + {@code errorCode})。
     */
    private void reject(HttpServletRequest request, HttpServletResponse response,
                        HttpStatus status, ResponseCodeEnum code) throws IOException {
        log.warn("[auth] {} {} -> {} ({})", request.getMethod(), request.getRequestURI(),
                status.value(), code.getErrorCode());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", code.getErrorMessage());
        body.put("path", request.getRequestURI());
        body.put("errorCode", code.getErrorCode());

        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write(JsonUtil.toJsonString(body));
        response.getWriter().flush();
    }
}
