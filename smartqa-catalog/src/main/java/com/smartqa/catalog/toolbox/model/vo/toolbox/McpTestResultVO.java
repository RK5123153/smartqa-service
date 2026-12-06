package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 连通性测试的结果。
 *
 * <p>⚠️ 测试失败也返回这个结构（{@code success=false} + 原因），<b>不是</b>抛异常 ——
 * 「连不上」是一个正常结论，用户要看到「为什么连不上」，而不是一个 500。
 * 只有「服务根本不存在」这种请求本身有问题的情况才抛业务异常。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class McpTestResultVO {

    /**
     * 通不通
     */
    private Boolean success;

    /**
     * 结论 / 失败原因
     */
    private String message;

    /**
     * 服务自述
     */
    private String description;

    /**
     * 是否需要 OAuth 授权
     */
    private Boolean oauthRequired;

    /**
     * 服务提供的工具
     */
    private List<McpToolVO> tools;

    /**
     * 服务暴露的资源
     */
    private List<McpResourceVO> resources;
}
