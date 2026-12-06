package com.smartqa.memory.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 组织智能体共享 DO —— 对应表 {@code t_org_agent_share}。
 *
 * <p>⚠️ {@code agent_id} 是<b>不透明字符串</b>:智能体住在 smartqa-catalog 服务里,
 * 本服务不 import 别的模块(ArchUnit + Maven 双重限制),也建不了外键。
 *
 * <p>⚠️ {@code scope_kb} / {@code scope_mcp} 是 jsonb 列,DO 里用 {@link String} 存 JSON 文本:
 * 读的时候 SQL 里写 {@code scope_kb::text AS scope_kb}(否则 pgjdbc 会返回 PGobject,映射不上),
 * 写的时候用 {@code CAST(#{scopeKb} AS jsonb)}。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_org_agent_share")
public class OrgAgentShareDO {

    /**
     * 共享记录 ID(uuid,由应用侧生成)
     */
    @TableId(type = IdType.INPUT)
    private String id;

    /**
     * 组织 ID(uuid)
     */
    private String organizationId;

    /**
     * 智能体 ID(不透明字符串)
     */
    private String agentId;

    /**
     * 智能体名称(冗余一份,免得前端再跨服务查)
     */
    private String agentName;

    /**
     * 智能体头像
     */
    private String agentAvatar;

    /**
     * 共享权限:admin / editor / viewer
     */
    private String permission;

    /**
     * 共享人用户 ID
     */
    private String sharedByUserId;

    /**
     * 共享人用户名
     */
    private String sharedByUsername;

    /**
     * 来源空间 ID
     */
    private Long sourceTenantId;

    /**
     * 可见知识库 ID 列表(JSON 数组文本)
     */
    private String scopeKb;

    /**
     * 可见知识库数量
     */
    private Integer scopeKbCount;

    /**
     * 是否允许联网搜索
     */
    private Boolean scopeWebSearch;

    /**
     * 可见 MCP 服务列表(JSON 数组文本)
     */
    private String scopeMcp;

    /**
     * 可见 MCP 服务数量
     */
    private Integer scopeMcpCount;

    /**
     * 软删标记
     */
    private Boolean deleted;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;

    /**
     * 更新时间
     */
    private Instant updateTime;
}
