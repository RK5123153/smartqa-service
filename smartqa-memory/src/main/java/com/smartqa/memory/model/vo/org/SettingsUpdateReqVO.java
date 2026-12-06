package com.smartqa.memory.model.vo.org;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.Map;

/**
 * 系统设置保存 —— 入参(I-9)。
 *
 * <p>设置项本身是自由键值对(前端设置中心有 21 个分区),所以这里直接收一个 Map。
 */
@Data
public class SettingsUpdateReqVO {

    /**
     * 要保存的设置项(键值对)
     */
    @NotNull(message = "设置项不能为空")
    private Map<String, Object> settings;

    /**
     * 作用域类型:system / tenant / user(默认 system)
     */
    private String scopeType;

    /**
     * 作用域 ID(默认空串)
     */
    private String scopeId;

    /**
     * 操作者用户 ID
     */
    private String operatorUserId;
}
