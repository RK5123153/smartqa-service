package com.smartqa.common.client.http;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Component;

/**
 * 远程服务地址解析 —— 把「服务名」变成「能连的 base URL」。
 *
 * <p>⚠️ <b>为什么不用 {@code @LoadBalanced} 的 RestClient.Builder</b>:
 * 那一套是「框架替你在 builder 上挂负载均衡」,好处是省事,坏处是
 * <b>出问题时看不出它到底连了哪台机器</b> —— 连不通只能一行行 debug 框架内部。
 * 这里显式做:从注册中心拿实例列表 → 轮询挑一个 → 拼出 URL,日志里直接看得见
 * 「这次调的是谁」。
 *
 * <p>⚠️ <b>注册中心里没有就退化成静态地址</b>({@code app.remote.*.url}):
 * 本地开发时可能只起了被调方、没起注册中心,这时整条链路不至于直接断。
 */
@Component
@Slf4j
public class RemoteServiceResolver {

    /** 注册中心客户端 */
    private final DiscoveryClient discoveryClient;

    /** 轮询游标 —— 多实例时轮流挑,避免全压在一台上 */
    private final AtomicInteger cursor = new AtomicInteger(0);

    public RemoteServiceResolver(DiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    /**
     * 解析服务地址。
     *
     * @param serviceId 服务名(等于目标服务的 {@code spring.application.name})
     * @param fallback  注册中心里找不到时的兜底地址(可以为空)
     * @return base URL(不带末尾斜杠)
     * @throws IllegalStateException 注册中心里没有、也没有兜底地址
     */
    public String resolve(String serviceId, String fallback) {
        List<ServiceInstance> instances = safeInstances(serviceId);
        if (instances == null || instances.isEmpty()) {
            if (fallback != null && !fallback.isBlank()) {
                log.info("[remote] 注册中心里没有 {} 实例,退化成静态地址 {}", serviceId, fallback);
                return trimSlash(fallback);
            }
            throw new IllegalStateException("找不到服务实例:" + serviceId
                    + "(注册中心没注册,也没有配静态兜底地址)");
        }
        int idx = Math.abs(cursor.getAndIncrement() % instances.size());
        ServiceInstance instance = instances.get(idx);
        String url = "http://" + instance.getHost() + ":" + instance.getPort();
        log.info("[remote] {} -> {} (第 {}/{} 个实例)",
                serviceId, url, idx + 1, instances.size());
        return url;
    }

    private List<ServiceInstance> safeInstances(String serviceId) {
        try {
            return discoveryClient.getInstances(serviceId);
        } catch (RuntimeException e) {
            // ⚠️ 注册中心连不上不该直接把调用打崩 —— 当「没有实例」处理,走静态兜底
            log.warn("[remote] 查询 {} 的实例失败:{}", serviceId, e.getMessage());
            return List.of();
        }
    }

    private static String trimSlash(String url) {
        return url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }
}
