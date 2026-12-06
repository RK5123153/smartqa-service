package com.smartqa.catalog.agent.model.vo.agent;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建智能体入参(A-3)。
 *
 * <p>依据 WeKnora {@code internal/handler/custom_agent.go:82-89} 的 {@code CreateAgentRequest}:
 * {@code name}(必填)、{@code description}、{@code avatar}、{@code config}。
 */
@Data
public class AgentCreateReqVO {

    /**
     * 展示名 —— 空名字报 {@code 20030 AGENT_NAME_EMPTY}
     */
    @NotBlank(message = "智能体名称不能为空")
    @Size(max = 60, message = "智能体名称不能超过 60 个字符")
    private String name;

    /**
     * 说明
     */
    @Size(max = 255, message = "智能体说明不能超过 255 个字符")
    private String description;

    /**
     * 头像(emoji / 图标名)。
     *
     * <p>⚠️ 长度在 API 边界就拒(见 WeKnora {@code custom_agent.go:135-154}):
     * 超长的头像以前会一路捅到 postgres,再以「value too long」的驱动错误返回 500 ——
     * 用户既不知道真实上限,还看到了一堆数据库内部信息。
     */
    @Size(max = 512, message = "智能体头像不能超过 512 个字符")
    private String avatar;

    /**
     * 配置体(可空;不传就用默认配置)
     */
    private AgentConfigVO config;
}
