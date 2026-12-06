package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 一个解析引擎 —— {@code GET /v13/engine/parser/list} 的元素。
 *
 * <p>⚠️ 字段名<b>小写开头</b>（WeKnora 那边是大写，Java 侧要显式映射）。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ParserEngineInfoVO {

    /**
     * 引擎名（docreader / mineru / paddleocr-vl …）
     */
    private String name;

    private String description;

    /**
     * 支持的文件类型
     */
    private List<String> fileTypes;

    /**
     * 现在能不能用
     */
    private Boolean available;

    /**
     * 不能用的原因
     */
    private String unavailableReason;
}
