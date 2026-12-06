package com.smartqa.catalog.toolbox.domain.dos;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * 模型管理 DO —— 对应**既有**表 {@code t_ai_model}。
 *
 * <p>⚠️ <b>为什么不直接用 {@code com.smartqa.catalog.domain.dos.AiModelDO}</b>：
 * 那个类是既有文件，而且同一个模块里还有别的实现者在动 catalog —— 改它容易撞车。
 * 这里另起一个只覆盖「模型管理」需要字段的 DO，映射同一张表，两边互不影响。
 *
 * <p>⚠️ <b>这里没有 apiKey 字段</b>：API Key 是秘密，走 {@code t_toolbox_credential}（密文）。
 * 表上只多了一列 {@code base_url}（非秘密的连接地址）。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("t_ai_model")
public class ToolboxModelDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /**
     * 模型 ID（全局唯一，同时是调用方能用的取值）
     */
    private String code;

    private String name;

    /**
     * provider 名（对应 application-models.yml 里的 app.models.<provider>）
     */
    private String provider;

    private String description;

    /**
     * 是否支持联网搜索
     */
    private Boolean webSearch;

    /**
     * 排序号
     */
    private Integer sortNo;

    /**
     * 软开关
     */
    private Boolean enabled;

    /**
     * 接口地址（相对地址会拼到 provider 的默认 base-url 上）
     */
    private String baseUrl;

    /**
     * 创建时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant createTime;

    /**
     * 更新时间（数据库默认值 CURRENT_TIMESTAMP）
     */
    private Instant updateTime;
}
