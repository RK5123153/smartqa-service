package com.smartqa.knowledge.support;

import com.smartqa.common.auth.AuthProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * <b>真 CORS 预检链</b>的单测 —— 走完整的 {@code DispatcherServlet} 链,不是直接调 {@code preHandle}。
 *
 * <p>⚠️ <b>为什么必须走真实链</b>:直接调 {@code preHandle} 测不出这个 bug ——
 * 预检在容器里的路径是 {@code DispatcherServlet.doDispatch → applyPreHandle → PreFlightHandler},
 * 而<b>预检链不经过 {@code ApiExceptionHandler}</b>,所以在闸门里抛的
 * {@link BizException} 冒成 <b>500</b>(浏览器只显示「跨域失败」,看不出是鉴权问题)。
 * 这条链只有真的发一个带 {@code Origin} + {@code Access-Control-Request-Method} 的
 * OPTIONS 请求才走得到。
 *
 * <p>⚠️ <b>为什么不用 {@code standaloneSetup}</b>:它默认只给
 * {@code RequestMappingHandlerAdapter},而预检最后落在 {@code PreFlightHttpRequestHandler}
 * (一个 {@code HttpRequestHandler})上 —— 没有 {@code HttpRequestHandlerAdapter}
 * 就报「No adapter for handler」,根本走不完这条链(真实 DispatcherServlet 默认注册了它)。
 * 所以这里用 {@code webAppContextSetup} + {@code @EnableWebMvc}:拿到的是
 * <b>和线上同一套 HandlerAdapter 的真实 MVC 环境</b>。
 *
 * <p>⚠️ <b>这个测试是「多一层防线」,不是「替代实测」</b>:MockMvc 的预检链
 * 和真实 Servlet 容器的预检链不完全一样(容器还有 Filter、真实 CORS 配置源)。
 * <b>最终仍要靠 qa 直连各端口发真 OPTIONS</b>(8084 / 8087 / 8089,不经网关)才算数。
 * 这个测试能保证的是:「以后有人把预检放行那行删了,构建会红」——
 * 而不是「预检在各种部署下都一定通」。
 */
class CorsPreflightChainTests {

    /** 探针控制器 —— 只为给 MVC 一个可映射的端点 */
    @org.springframework.web.bind.annotation.RestController
    static class ProbeController {

        @org.springframework.web.bind.annotation.GetMapping("/v1/knowledge-bases/list")
        String list() {
            return "ok";
        }
    }

    @Configuration
    @EnableWebMvc
    static class WebConfig implements WebMvcConfigurer {

        @Bean
        ProbeController probeController() {
            return new ProbeController();
        }

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(new AuthRequiredInterceptor(new AuthProperties()));
        }
    }

    private static MockMvc mockMvc() {
        AnnotationConfigWebApplicationContext context = new AnnotationConfigWebApplicationContext();
        // ⚠️ @EnableWebMvc 要建 resourceHandlerMapping,没有 ServletContext 会抛「No ServletContext set」
        context.setServletContext(new org.springframework.mock.web.MockServletContext());
        context.register(WebConfig.class);
        context.refresh();
        return MockMvcBuilders.webAppContextSetup(context).build();
    }

    @AfterEach
    void clearIdentity() {
        com.smartqa.common.auth.AuthContext.clear();
    }

    @Test
    @DisplayName("真预检(Origin + Access-Control-Request-Method 都在)→ 走完 CORS 链,不是 500")
    void preflightGoesThroughCorsChain() throws Exception {
        mockMvc().perform(options("/v1/knowledge-bases/list")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("裸 OPTIONS → 仍然走闸门(无身份 → 20090),不能被预检规则顺手放过")
    void bareOptionsStillHitsTheGate() {
        Exception thrown = assertThrows(Exception.class,
                () -> mockMvc().perform(options("/v1/knowledge-bases/list")));

        BizException biz = findBizException(thrown);
        assertNotNull(biz, "裸 OPTIONS 必须被闸门拦下,却没看到 BizException: " + thrown);
        assertEquals(ResponseCodeEnum.AUTH_REQUIRED.getErrorCode(), biz.getErrorCode(),
                "裸 OPTIONS 必须回 20090 AUTH_REQUIRED");
    }

    /** 沿着 cause 链找 BizException(MockMvc 会把它包起来) */
    private static BizException findBizException(Throwable throwable) {
        for (Throwable t = throwable; t != null; t = t.getCause()) {
            if (t instanceof BizException biz) {
                return biz;
            }
        }
        return null;
    }
}
