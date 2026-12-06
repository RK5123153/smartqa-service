package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * stdio 传输的启动配置 —— MCP Server 是个本地进程。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class McpStdioConfigVO {

    /**
     * 启动命令：uvx / npx
     */
    private String command;

    /**
     * 命令参数
     */
    private List<String> args;
}
