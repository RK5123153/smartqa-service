package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 把智能体共享到组织 —— 入参(A-15)。
 *
 * <p>⚠️ {@code id} 是 <b>agentId</b>(不是共享记录 id),{@code shareId} 才是共享记录 id。
 */
@Data
public class AgentShareCreateReqVO {

    /**
     * 智能体 ID(不透明字符串/数字)
     */
    @NotNull(message = "智能体 ID 不能为空")
    private Long id;

    /**
     * 组织 ID(UUID)
     */
    @NotBlank(message = "组织 ID 不能为空")
    private String organizationId;

    /**
     * 共享权限:admin / editor / viewer
     */
    @NotBlank(message = "权限不能为空")
    private String permission;

    /**
     * 智能体名称(冗余一份,免得前端再跨服务查)
     */
    private String agentName;

    /**
     * 智能体头像
     */
    private String agentAvatar;

    /**
     * 可见知识库 ID 列表
     */
    private java.util.List<String> scopeKb;

    /**
     * 是否允许联网搜索
     */
    private Boolean scopeWebSearch;

    /**
     * 可见 MCP 服务列表
     */
    private java.util.List<String> scopeMcp;

    /**
     * 操作者用户 ID(共享人)
     */
    private String operatorUserId;
}
