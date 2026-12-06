package com.smartqa.chat.automation.service;

import com.smartqa.chat.model.vo.automation.AutomationTriggerVO;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 触发条件校验与排期的测试 —— <b>不起 Spring 上下文,不连数据库,不烧 token</b>。
 *
 * <p>验的是最要命的那一环:<b>非法 cron 必须在落库之前就被拦下来</b>。
 * 放过去的话,调度器每一轮都会拿着一条坏表达式去算时间,
 * 轻则这个任务永远不跑,重则整个调度轮询被一条脏数据带崩。
 */
class AutomationTriggerServiceTests {

    private final AutomationTriggerService service = new AutomationTriggerService();

    @Test
    @DisplayName("6 段(秒起)cron → 合法,能算出未来 3 次触发时间")
    void validSixFieldCron() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron")
                .expr("0 0 9 * * MON-FRI")
                .build();

        List<String> runs = service.nextRuns(trigger, 3);

        assertEquals(3, runs.size(), "应该返回 3 次触发时间");
        for (String run : runs) {
            assertNotNull(Instant.parse(run), "触发时间必须是合法的 ISO-8601 时刻:" + run);
        }
        // 9 点整 → 触发时刻的「时」必须是 9
        assertEquals(9, Instant.parse(runs.get(0)).atZone(java.time.ZoneOffset.UTC).getHour());
    }

    @Test
    @DisplayName("5 段(分钟起)cron → 20054(本期只认 6 段秒起)")
    void fiveFieldCronRejected() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron")
                .expr("0 9 * * MON-FRI")
                .build();

        BizException e = assertThrows(BizException.class, () -> service.validate(trigger));
        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(), e.getErrorCode());
    }

    @Test
    @DisplayName("@daily 这类 descriptor → 20054(本期不支持)")
    void descriptorRejected() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron")
                .expr("@daily")
                .build();

        BizException e = assertThrows(BizException.class, () -> service.validate(trigger));
        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(), e.getErrorCode());
        assertTrue(e.getMessage().contains("描述符"), "错误文案要说清楚是描述符的问题:" + e.getMessage());
    }

    @Test
    @DisplayName("乱七八糟的表达式 → 20054")
    void garbageCronRejected() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron")
                .expr("这不是 cron")
                .build();

        BizException e = assertThrows(BizException.class, () -> service.validate(trigger));
        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(), e.getErrorCode());
    }

    @Test
    @DisplayName("cron 表达式为空 / 类型不认识 / 整个触发条件为空 → 都是 20054")
    void missingFieldsRejected() {
        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(),
                assertThrows(BizException.class,
                        () -> service.validate(AutomationTriggerVO.builder().type("cron").build()))
                        .getErrorCode());
        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(),
                assertThrows(BizException.class,
                        () -> service.validate(AutomationTriggerVO.builder().type("webhook").build()))
                        .getErrorCode());
        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(),
                assertThrows(BizException.class, () -> service.validate(null)).getErrorCode());
    }

    @Test
    @DisplayName("时区名不认识 → 20054(不能让调度器拿着错时区去算时间)")
    void badTimezoneRejected() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron")
                .expr("0 0 9 * * *")
                .timezone("Mars/Olympus_Mons")
                .build();

        BizException e = assertThrows(BizException.class, () -> service.validate(trigger));
        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(), e.getErrorCode());
    }

    @Test
    @DisplayName("带时区 → 触发时刻按那个时区的「本地 9 点」算,不是 UTC 的 9 点")
    void timezoneShiftsTrigger() {
        AutomationTriggerVO utc = AutomationTriggerVO.builder()
                .type("cron").expr("0 0 9 * * *").build();
        AutomationTriggerVO shanghai = AutomationTriggerVO.builder()
                .type("cron").expr("0 0 9 * * *").timezone("Asia/Shanghai").build();

        Instant utcRun = service.nextRunAt(utc, Instant.parse("2026-12-06T00:00:00Z"));
        Instant shRun = service.nextRunAt(shanghai, Instant.parse("2026-12-06T00:00:00Z"));

        assertEquals(9, utcRun.atZone(java.time.ZoneOffset.UTC).getHour(), "UTC 的 9 点就是 9 点");
        assertEquals(1, shRun.atZone(java.time.ZoneOffset.UTC).getHour(),
                "东八区的本地 9 点 = UTC 的 1 点");
    }

    @Test
    @DisplayName("一次性触发:时间在将来 → 有下次;时间在过去 → 没有下次")
    void onceTrigger() {
        AutomationTriggerVO future = AutomationTriggerVO.builder()
                .type("once").at("2030-01-01T00:00:00Z").build();
        AutomationTriggerVO past = AutomationTriggerVO.builder()
                .type("once").at("2020-01-01T00:00:00Z").build();

        assertNotNull(service.nextRunAt(future, Instant.parse("2026-12-06T00:00:00Z")));
        assertNull(service.nextRunAt(past, Instant.parse("2026-12-06T00:00:00Z")),
                "一次性任务的时间过去了就没有下次了(前端显示「调度已结束」)");
    }

    @Test
    @DisplayName("一次性触发的时间不是 RFC3339 → 20054")
    void badOnceTimeRejected() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("once").at("下周一早上").build();

        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(),
                assertThrows(BizException.class, () -> service.validate(trigger)).getErrorCode());
    }

    // ─────────────────── 最小触发间隔(行为变更) ───────────────────

    @Test
    @DisplayName("每秒触发 → 20054(没有下限时它能落库,配上 30s 轮询就是自伤式 DoS)")
    void everySecondRejected() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron").expr("* * * * * *").build();

        BizException e = assertThrows(BizException.class, () -> service.checkInterval(trigger));
        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(), e.getErrorCode());
        assertTrue(e.getMessage().contains("最短间隔"), "文案要说出是间隔的问题:" + e.getMessage());
    }

    @Test
    @DisplayName("每分钟触发 → 20054(1 分钟 < 5 分钟下限)")
    void everyMinuteRejected() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron").expr("0 * * * * *").build();

        assertEquals(ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID.getErrorCode(),
                assertThrows(BizException.class, () -> service.checkInterval(trigger)).getErrorCode());
    }

    @Test
    @DisplayName("每 5 分钟触发 → 放行(正好等于下限)")
    void everyFiveMinutesAllowed() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron").expr("0 */5 * * * *").build();

        assertDoesNotThrow(() -> service.checkInterval(trigger));
    }

    @Test
    @DisplayName("每天 9 点 → 放行(间隔远大于下限)")
    void dailyAllowed() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron").expr("0 0 9 * * *").build();

        assertDoesNotThrow(() -> service.checkInterval(trigger));
    }

    @Test
    @DisplayName("间隔检查只管 cron,一次性触发不受影响")
    void onceTriggerNotSubjectToInterval() {
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("once").at("2030-01-01T00:00:00Z").build();

        assertDoesNotThrow(() -> service.checkInterval(trigger));
    }

    @Test
    @DisplayName("间隔检查不改 validate() 的语义 —— 调度器重算下次触发时间不会被它拦")
    void validateUnaffectedByInterval() {
        // ⚠️ 存量秒级 cron 已经在库里了:调度器每轮都要重算它们的 next_run_at,
        //    如果把间隔检查塞进 validate(),这些任务会静默停止调度(等于偷偷改用户数据)。
        AutomationTriggerVO trigger = AutomationTriggerVO.builder()
                .type("cron").expr("* * * * * *").build();

        assertDoesNotThrow(() -> service.validate(trigger));
        assertDoesNotThrow(() -> service.nextRunAt(trigger, Instant.parse("2026-12-06T00:00:00Z")));
    }
}
