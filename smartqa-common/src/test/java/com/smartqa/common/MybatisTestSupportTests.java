package com.smartqa.common;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link MybatisTestSupport} 的门禁测试 —— 把「默认不连库」钉死。
 *
 * <p>⚠️ 为什么值得单测:历史上这里默认连 {@code robot} 库,于是
 * 「catalog 19 条测试 12 条报 relation does not exist」看起来像代码缺陷、实际是连错库;
 * 更危险的是它让人以为「测试跑过了」。这个测试保证:谁再往回加默认值,这里立刻红。
 *
 * <p>跑法:不传 {@code -Dpostgres.url} 也不设 {@code POSTGRES_URL} 时才会真正断言;
 * 已经指定了库就跳过(用 {@link Assumptions} 跳过,不是假通过)。
 */
class MybatisTestSupportTests {

    @Test
    @DisplayName("没指定 postgres.url / POSTGRES_URL → 立刻失败并说明该连哪个库")
    void failsFastWithoutUrl() {
        boolean urlProvided = isNotBlank(System.getProperty("postgres.url"))
                || isNotBlank(System.getenv("POSTGRES_URL"));
        Assumptions.assumeFalse(urlProvided,
                "本次运行显式指定了库,跳过「默认不连库」的断言(请在不带 -Dpostgres.url 的情况下跑一遍)");

        IllegalStateException ex = assertThrows(IllegalStateException.class, MybatisTestSupport::dataSource);

        String message = ex.getMessage();
        assertTrue(message.contains("postgres.url"), "提示里要写清该传哪个参数:" + message);
        assertTrue(message.contains("POSTGRES_URL"), "提示里要写清环境变量名:" + message);
        assertTrue(message.contains("pg_catalog") && message.contains("pg_chat")
                        && message.contains("pg_knowledge") && message.contains("pg_retrieval"),
                "提示里要带模块→库的对照表:" + message);
        assertTrue(message.contains("robot") || message.contains("写脏"),
                "提示里要说明为什么不给默认值:" + message);
    }

    private static boolean isNotBlank(String value) {
        return value != null && !value.isBlank();
    }
}
