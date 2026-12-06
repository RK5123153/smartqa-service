package com.smartqa.chat.model.vo.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 流式对话的入参 —— {@code POST /v1/chat/completions}。
 *
 * <p><b>为什么用 POST 而不是 GET</b>:GET 的参数长度有上限(各网关还不一样),
 * 用户贴一大段代码或长文时会被截断、直接 414;对话接口天生就是「长文本进」,POST + JSON 才靠谱。
 *
 * <p>⚠️ <b>「有默认值」的两个字段刻意保持 null</b>(不写 {@code @Builder.Default}):
 * 默认值统一由读法 {@link #networkSearchEnabled()} / {@link #temperatureOrDefault()} 给,
 * 字段本身留 null 才能区分「前端没传」和「前端传了 false / 0.7」——
 * 智能体配置要覆盖「没传的那一项」,一旦字段自带默认值就再也分不清了。
 * (Jackson 走无参构造 + setter,本来拿到的就是 null,这里只是让 builder 也一致。)
 *
 * <p>校验由控制器上的 {@code @Valid} 触发,失败走 {@code ApiExceptionHandler} → 400。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AiChatReqVO {

    public static final double DEFAULT_TEMPERATURE = 0.7;

    @NotBlank(message = "用户消息不能为空")
    @Size(max = 20000, message = "用户消息过长")
    private String message;

    /**
     * 对话 ID —— 同一个 ID 共享上下文记忆,不同 ID 互不干扰。
     *
     * <p>不传 = 落 {@code default}(所有不传 chatId 的请求共用一个会话)。
     */
    private String chatId;

    /**
     * 想要调用的模型名称。
     *
     * <p>取值规则和别处的 {@code ?model=} 一致(见 {@code ChatModelRouter}):provider 名 / 别名 /
     * 数据库模型清单({@code t_ai_model})里的 code / 完整的模型 ID 都认。
     *
     * <p>⚠️ 不传 = 走默认 provider 的默认模型,<b>不是报错</b> —— 前端不传 model 这个接口照样能用
     * (教程里写的是 {@code @NotBlank},这里放宽成「可空」更贴合本项目的路由规则)。
     */
    private String modelName;

    /**
     * ⚠️ 只有「provider 配了 {@code web-search}」的模型才支持;不支持的模型传 {@code true}
     * 会直接 400,不会静默降级(静默降级会让用户以为搜过了)。
     *
     * <p>null = 前端没传(见类注释);读法见 {@link #networkSearchEnabled()}。
     */
    private Boolean networkSearch;

    /**
     * 温度值(0 ~ 2);不传 = {@link #DEFAULT_TEMPERATURE}。
     *
     * <p>null = 前端没传(见类注释);读法见 {@link #temperatureOrDefault()}。
     */
    private Double temperature;

    /**
     * 要启用的工具 —— 逗号分隔的短名,{@code all} = 全开,{@code none} = 全关。
     *
     * <p>不传 = 用配置的默认工具({@code app.tools.default-tools});规则和 {@code ?tools=} 完全一样。
     */
    private String tools;

    /**
     * 智能体 ID —— 传了就按该智能体的配置执行(系统提示词 / 模型 / 温度 / 工具 / 联网搜索)。
     *
     * <p>⚠️ <b>不传 = 行为与没有智能体这个概念时完全一致</b>,不要在这里加任何兜底逻辑。
     *
     * <p>覆盖规则是「请求显式传的优先,智能体只填没传的那几项」,
     * 具体合并逻辑见 {@code EffectiveChatParams}(纯函数,有单测钉住)。
     */
    private Long agentId;

    public boolean networkSearchEnabled() {
        return Boolean.TRUE.equals(networkSearch);
    }

    public double temperatureOrDefault() {
        return (temperature == null) ? DEFAULT_TEMPERATURE : temperature;
    }
}
