package com.smartqa.catalog.toolbox.model.vo.toolbox;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.Map;

/**
 * 引擎配置的新建 / 修改入参（通用形态）。
 *
 * <p>修改时 {@code id} 必填、其余「传了才改」。
 */
@Data
public class EngineSaveReqVO {

    /**
     * 修改时必填
     */
    private String id;

    /**
     * 唯一键（新建时给；不给就按 name 生成）
     */
    private String code;

    /**
     * 分区：vectorstore / storage / sandbox / websearch
     */
    private String category;

    @NotBlank(message = "名称不能为空")
    private String name;

    private String description;

    /**
     * 分区配置体
     */
    private Map<String, Object> config;

    /**
     * 索引配置体
     *
     * <p>⚠️ <b>整体替换，不深合并</b>（和 {@code config} 不同）：不传就保持原值，
     * 传了就整份覆盖 —— 目前唯一调用方是前端整份回传，安全。
     * 但<b>只传部分字段会把其余的抹掉</b>；以后开放给外部消费者前，要先对齐
     * {@code config} 的 {@code mergeConfig}。
     *
     * <p>⚠️ <b>回传只搬标量字段</b>：前端只回传 {@code string|number|boolean} 类型的索引字段。
     * 现在没丢字段，<b>仅仅因为</b> {@code ToolboxEngineTypeService} 里各向量库类型的
     * {@code indexFields} 全是扁平标量 —— 哪天加了对象 / 数组类型的索引字段，回传就会静默丢掉。
     */
    private Map<String, Object> indexConfig;

    /**
     * 状态：active / disabled
     */
    private String status;

    /**
     * 是否默认项
     */
    private Boolean isDefault;
}
