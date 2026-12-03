package com.smartqa.common.support;


/**
 * 一轮对话的元信息 —— 模型名 / token 用量 / 是否用了联网搜索。
 *
 * <p>⚠️ <b>为什么放在 common</b>:chat 服务产出它,记忆服务消费它(要写进归档),
 * 而两边不能互相依赖(chat 不该依赖 memory 的包,memory 也不该依赖 chat 的)。
 * 契约层(common)是唯一能放「双方都要认的东西」的地方。
 *
 * @param model      这一轮实际用的模型名
 * @param totalTokens 这一轮的 token 总用量(思考 + 正文)
 * @param webSearch  这一轮是否触发了联网搜索
 */
public record TurnMeta(String model, Integer totalTokens, boolean webSearch) {

    /**
     * 常见的「不联网搜索」那一轮 —— 少写一个参数。
     */
    public TurnMeta(String model, Integer totalTokens) {
        this(model, totalTokens, false);
    }

    /**
     * 空的元信息 —— 这一轮没拿到 usage。
     */
    public static TurnMeta empty() {
        return new TurnMeta(null, null, false);
    }

    /**
     * 复制一份,只换 webSearch 标记。
     */
    public TurnMeta withWebSearch(boolean webSearch) {
        return new TurnMeta(model, totalTokens, webSearch);
    }
}
