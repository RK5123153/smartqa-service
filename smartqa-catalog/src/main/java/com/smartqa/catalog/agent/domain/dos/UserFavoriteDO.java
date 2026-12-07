package com.smartqa.catalog.agent.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 用户收藏 DO —— 对应表 {@code t_user_favorite}(库 pg_catalog)。
 *
 * <p><b>这是一张全局收藏表</b>:{@code resource_type} 区分资源种类
 * (agent / kb / artifact …),{@code resource_id} 是资源的<b>不透明字符串</b>。
 * 目前只有智能体在用,但表是通用的 —— 知识库收藏将来直接复用,不用再开一张表。
 *
 * <p>⚠️ {@code resource_id} 存字符串而不是 bigint:不同资源的 ID 形态不一样
 * (智能体是自增 bigint,知识库是业务编码,产物是 UUID),统一存字符串省得以后改表。
 *
 * <p>⚠️ 软删手写条件,不用 {@code @TableLogic}(PG boolean 会报错)。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_user_favorite")
public class UserFavoriteDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 收藏人用户 ID —— ⚠️ <b>不透明字符串</b>(与 {@code t_user.id} 同型)
     */
    private String userId;

    /**
     * 资源类型:agent | kb | artifact …
     */
    private String resourceType;

    /**
     * 资源 ID(不透明字符串)
     */
    private String resourceId;

    /**
     * 逻辑删除标记
     */
    private Boolean deleted;

    /**
     * 创建时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant createTime;

    /**
     * 更新时间(数据库默认值 CURRENT_TIMESTAMP)
     */
    private Instant updateTime;
}
