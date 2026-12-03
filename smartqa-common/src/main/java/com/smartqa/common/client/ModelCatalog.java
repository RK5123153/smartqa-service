package com.smartqa.common.client;

import com.smartqa.common.api.CatalogModel;
import java.util.List;

/**
 * 模型清单的只读查询能力 —— <b>跨服务契约</b>。
 *
 * <p>⚠️ <b>为什么定义在 common 而不是 catalog</b>:chat 服务要按「模型 ID / 展示名」反查
 * 「该调哪个 provider 的哪个模型」(见 {@code ChatModelRouter}),catalog 服务要提供这份数据。
 * 如果接口放在 catalog 的包里,common 就得依赖 catalog —— 而 catalog 又依赖 common,
 * Maven 直接报循环依赖。契约层(common)是唯一能放「双方都要认的东西」的地方。
 *
 * <p>⚠️ <b>实现方有两个</b>:
 * <ul>
 *   <li>catalog 服务里:真查库(t_ai_model);</li>
 *   <li>chat 服务里:本地缓存 + 定期从 catalog 服务拉 —— 见 {@code CachingModelCatalog}。
 *       聊天请求每次都同步问一次 catalog 是不合理的(多一跳,还把 catalog 的可用性
 *       变成聊天链路的前置条件)。</li>
 * </ul>
 */
@FunctionalInterface
public interface ModelCatalog {

    /**
     * 列出所有<b>启用</b>的模型(按 sort_no, id 排)。
     *
     * <p>⚠️ 只给「启用」的:停用的模型不该还能被调起来。
     *
     * @return 启用中的模型清单(可能为空列表,不会是 null)
     */
    List<CatalogModel> listEnabled();
}
