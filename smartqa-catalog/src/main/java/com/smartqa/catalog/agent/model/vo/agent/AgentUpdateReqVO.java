package com.smartqa.catalog.agent.model.vo.agent;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 编辑智能体入参(A-4)—— <b>全指针语义</b>。
 *
 * <p>⚠️ <b>没带的字段 = 保留原值</b>,不是「置空」(照搬 WeKnora
 * {@code internal/handler/custom_agent.go:214-222} 的 {@code UpdateAgentRequest})。
 * WeKnora 的注释里写明了为什么:以前 PUT 只带 config,会静默把 avatar 清零却仍返回 200。
 *
 * <p>所以三个展示字段都用包装类型:
 * <ul>
 *   <li>{@code name} 没传 = 保留;传空串 = 非法(报 {@code 20030});</li>
 *   <li>{@code description} 没传 = 保留;传空串 = 清空;</li>
 *   <li>{@code avatar} 没传 = 保留;传空串 = 清空。</li>
 * </ul>
 */
@Data
public class AgentUpdateReqVO {

    /**
     * 智能体 ID
     */
    @NotNull(message = "智能体ID不能为空")
    private Long id;

    /**
     * 展示名(不传 = 保留)
     */
    @Size(max = 60, message = "智能体名称不能超过 60 个字符")
    private String name;

    /**
     * 说明(不传 = 保留;传空串 = 清空)
     */
    @Size(max = 255, message = "智能体说明不能超过 255 个字符")
    private String description;

    /**
     * 头像(不传 = 保留;传空串 = 清空)
     */
    @Size(max = 512, message = "智能体头像不能超过 512 个字符")
    private String avatar;

    /**
     * 配置体(不传 = 整块保留;带了 = 逐字段合并,没带的字段仍保留原值)
     */
    private AgentConfigVO config;
}
