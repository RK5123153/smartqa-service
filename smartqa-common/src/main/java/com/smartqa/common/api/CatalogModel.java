package com.smartqa.common.api;


/**
 * 模型清单的一行 —— <b>跨服务契约</b>。
 *
 * <p>⚠️ <b>为什么不直接把 DO 传过去</b>:{@code AiModelDO} 是 catalog 服务的数据库实体,
 * 带 create_time / update_time 这些只有它自己关心的列。契约层要的是「调用方需要的那几个字段」,
 * 不是「对方的整张表」。这样:
 * <ul>
 *   <li>catalog 服务的表结构变了,只要契约不变,其它服务就不用跟着改;</li>
 *   <li>DTO 里没有 {@code deleted} 之类的内部字段,不会不小心把「已删除的模型」传出去;</li>
 *   <li>序列化后的形状是稳定的 —— catalog 换数据库也不影响别人。</li>
 * </ul>
 *
 * @param code        模型 ID(厂商认的真 ID,前端模型选择器给的就是它)
 * @param name        展示名(前端摆给用户看的)
 * @param provider    provider 名(对应 application-models.yml 里的 key)
 * @param description 描述
 * @param webSearch   这个模型是否支持联网搜索
 * @param sortNo      排序号
 * @param enabled     是否启用
 */
public record CatalogModel(String code, String name, String provider, String description,
                            Boolean webSearch, Integer sortNo, Boolean enabled) {

    /**
     * 是否启用 —— null 当作「启用」(库里 enabled 是 NOT NULL DEFAULT true,这里只是兜底)。
     */
    public boolean isEnabled() {
        return enabled == null || enabled;
    }
}
