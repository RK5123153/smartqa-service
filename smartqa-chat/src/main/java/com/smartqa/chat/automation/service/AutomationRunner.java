package com.smartqa.chat.automation.service;

import com.smartqa.chat.domain.dos.AiAutomationDO;

/**
 * 自动化执行端口 —— 「到点了到底跑什么」。
 *
 * <p>抽成接口是为了<b>测试不烧 token</b>:service 层只管状态流转,
 * 「真的去调模型」这一步由实现类负责,单测里换成假实现就行。
 *
 * <p>⚠️ 实现类<b>抛异常 = 这次运行失败</b>(失败原因会被记进运行历史的 {@code error} 列)。
 */
public interface AutomationRunner {

    /**
     * 跑一次自动化。
     *
     * @param automation  自动化任务
     * @param instruction 渲染占位符之后的指令正文
     * @param sessionId   本次运行开出来的会话 ID(运行记录里要记它)
     * @return 本次运行的正文
     */
    String execute(AiAutomationDO automation, String instruction, String sessionId);
}
