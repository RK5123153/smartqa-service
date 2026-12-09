package com.smartqa.chat.service;

import com.smartqa.chat.model.agent.AgentConfig;
import java.util.Optional;

/**
 * 读智能体配置 —— <b>跨服务契约</b>(chat → catalog)。
 *
 * <p>⚠️ <b>为什么不让 chat 直连 catalog 的库</b>:智能体配置在 catalog 服务手里,
 * chat 直连它的库是微服务里最典型的反模式(数据所有权被打破)——
 * 和 {@code RemoteModelCatalog} 那条注释说的是同一件事。
 *
 * <p>⚠️ <b>查不到必须返回 {@link Optional#empty()} 而不是抛异常</b>:
 * 对话主链路的可用性不能挂在 catalog 上 —— catalog 抖一下,所有带 agentId 的对话就全挂。
 * 查不到就退化成「没有智能体」,行为与前端没传 agentId 完全一致。
 */
public interface AgentConfigClient {

    /**
     * 按 ID 读智能体配置。
     *
     * @param agentId 智能体 ID
     * @param userId  当前用户 ID —— <b>归属校验用</b>。传了 catalog 才会按可见性判
     *                (A 传 B 的 agentId 会拿不到,退化成「没有智能体」);传 null 则只判存在。
     *                ⚠️ 不传等于放弃归属校验:对话会按别人的智能体配置跑。
     * @return 配置;查不到 / 智能体被停用 / 该用户不可见 / 服务异常时返回 {@link Optional#empty()}
     */
    Optional<AgentConfig> findById(Long agentId, String userId);
}
