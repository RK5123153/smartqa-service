package com.smartqa.knowledge;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 知识入库的 <b>worker 角色</b> —— 消费 RocketMQ 消息,做切块 + 向量化。
 *
 * <p>⚠️ <b>它和 {@code KnowledgeApplication} 是同一份代码、两种角色</b>:
 * <ul>
 *   <li>{@code api} 角色(默认):接上传请求、落库、发消息 —— 不做重活;</li>
 *   <li>{@code worker} 角色:从消息队列取活干 —— 不接 HTTP 请求。</li>
 * </ul>
 * 拆成两个进程的理由:向量化要几十秒(调 embedding 接口),放在 API 进程里
 * 会占着它的线程和内存;而且 API 重启时消息还在队列里,worker 接着干,活不会丢。
 *
 * <p>⚠️ <b>不 scanBasePackages = "com.smartqa" 那套</b>:worker 不该建 controller、
 * 不该接请求 —— 它只干活。
 */
@SpringBootApplication(scanBasePackages = {"com.smartqa.knowledge", "com.smartqa.common"})
public class KnowledgeWorkerApplication {

    public static void main(String[] args) {
        SpringApplication app = new SpringApplication(KnowledgeWorkerApplication.class);
        // ⚠️ 激活 "worker" profile → 加载 application-worker.yml(端口 8087 / role=worker / 独立服务名)。
        //    worker 和 api 共用同一份 application.yml(同一个 jar),yml 里只能放 api 那套值,
        //    worker 的值必须单独一个 profile 文件 —— 于是 IDEA 里直接右键 Run 就能起对,
        //    不用再手填 --server.port=8087 --app.knowledge.role=worker。
        // ⚠️ 命令行参数 / 环境变量的优先级更高,仍然覆盖得了这里的值(deploy/start-all.sh 就是那么传的)。
        app.setAdditionalProfiles("worker");
        app.run(args);
    }
}
