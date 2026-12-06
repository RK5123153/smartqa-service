package com.smartqa.chat.automation.service;

import com.smartqa.chat.model.vo.automation.AutomationTriggerVO;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

/**
 * 触发条件的校验与排期 —— 「这个 cron 到底合不合法」「下一次什么时候跑」。
 *
 * <p><b>cron 格式定死 6 段(秒起)</b>:{@code 秒 分 时 日 月 周}。
 * 用的是 Spring 自带的 {@link CronExpression}(零依赖,Spring Boot 自带)。
 *
 * <p>⚠️ <b>为什么不用 WeKnora 那套 {@code robfig/cron/v3} 双 parser</b>:
 * WeKnora 同时支持 5 段(分钟起)/ 6 段(秒起)/ {@code @daily} 这类 descriptor,
 * 三种写法混在一起,同一个字段的含义要靠运行时才能确定 —— 前端表单根本没法校验。
 * 本项目只留一种:<b>6 段秒起</b>。
 *
 * <p>⚠️ <b>{@code @daily} 这类 descriptor 本期不支持</b>:虽然 Spring 的
 * {@code CronExpression} 原生认它们,但「秒起」是我们对外承诺的格式,
 * 放进来一个「分钟起」的语义会让「下一次什么时候跑」变得不可预期。
 * 非法表达式一律抛业务异常({@code 20054 AUTOMATION_TRIGGER_INVALID}),不让调度器炸。
 *
 * <p>⚠️ <b>时区</b>:{@code timezone} 是 IANA 名(如 {@code Asia/Shanghai}),空 = UTC。
 * cron 的「9 点」是<b>本地时间</b>的 9 点 —— 换时区就得换触发时刻,这是 cron 的固有语义。
 */
@Service
public class AutomationTriggerService {

    /**
     * 触发类型:周期
     */
    public static final String TYPE_CRON = "cron";

    /**
     * 触发类型:一次性
     */
    public static final String TYPE_ONCE = "once";

    /**
     * 校验接口默认返回几次触发时间
     */
    public static final int DEFAULT_NEXT_RUNS = 3;

    /**
     * 两次触发之间允许的最短间隔(分钟)—— 与 WeKnora 的 {@code DefaultMinInterval} 一致。
     *
     * <p>⚠️ <b>没有下限时 {@code * * * * * *} 这种每秒 cron 也能落库</b>:配上 30 秒轮询 + 无界队列,
     * 一个这样的任务就能把调度器和模型调用打满 —— 自伤式 DoS。
     *
     * <p>⚠️ <b>回退方式:把这个常量改成 0</b>,{@link #checkInterval} 会直接短路放行,
     * 单文件单常量、不用回滚任何代码。
     */
    public static final long MIN_INTERVAL_MINUTES = 5L;

    /**
     * 检查间隔下限要看未来多少次触发 —— 64 次足以覆盖「每天 1 次」也能看出一周内的疏密。
     */
    private static final int INTERVAL_CHECK_SAMPLES = 64;

    /**
     * 构造「触发条件不合法」的业务异常。
     *
     * <p>⚠️ <b>必须用 {@code new BizException(code.getErrorCode(), 文案)}</b>:
     * {@code BizException} <b>没有</b> {@code (枚举, 动态文案)} 那个构造器 ——
     * 只有 {@code (BaseExceptionInterface)} / {@code (String, String)} / {@code (…, HttpStatus)} 三个。
     */
    private static BizException invalid(String detail) {
        ResponseCodeEnum code = ResponseCodeEnum.AUTOMATION_TRIGGER_INVALID;
        return new BizException(code.getErrorCode(), code.getErrorMessage() + ":" + detail);
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    /**
     * 校验触发条件 —— 非法就抛业务异常。
     *
     * @param trigger 触发条件
     * @throws BizException 触发条件不合法(20054)
     */
    public void validate(AutomationTriggerVO trigger) {
        if (trigger == null) {
            throw invalid("触发条件不能为空");
        }
        String type = trim(trigger.getType());
        if (type.isEmpty()) {
            throw invalid("触发类型不能为空(cron / once)");
        }
        switch (type) {
            case TYPE_CRON -> validateCron(trigger);
            case TYPE_ONCE -> validateOnce(trigger);
            default -> throw invalid("不支持的触发类型:" + type + "(只支持 cron / once)");
        }
        // 时区单独校验:类型对了但时区写错,也不能让调度器拿着一个错的时区去算时间
        zoneOf(trigger.getTimezone());
    }

    /**
     * 拒绝「两次触发挨得太近」的 cron —— 照 WeKnora 的 {@code CheckInterval}。
     *
     * <p>⚠️ <b>看的是未来 64 次的相邻间隔,不是「最小间隔字段」</b>:这样「每秒一次」
     * 和「每 2 秒一次」这类「看着不像高频、实际某一刻会连发」的表达式都能拦住。
     *
     * @param trigger 触发条件(只对 cron 生效)
     * @throws BizException 存在间隔小于下限的触发对(20054)
     */
    public void checkInterval(AutomationTriggerVO trigger) {
        if (MIN_INTERVAL_MINUTES <= 0 || !TYPE_CRON.equals(trim(trigger.getType()))) {
            return;
        }
        ZoneId zone = zoneOf(trigger.getTimezone());
        CronExpression cron = parseCron(trigger.getExpr());
        long minSeconds = MIN_INTERVAL_MINUTES * 60L;
        LocalDateTime cursor = LocalDateTime.ofInstant(Instant.now(), zone);
        LocalDateTime previous = null;
        for (int i = 0; i < INTERVAL_CHECK_SAMPLES; i++) {
            LocalDateTime next = cron.next(cursor);
            if (next == null) {
                return;
            }
            if (previous != null) {
                long gap = next.toEpochSecond(zone.getRules().getOffset(next))
                        - previous.toEpochSecond(zone.getRules().getOffset(previous));
                if (gap < minSeconds) {
                    throw invalid("两次触发只隔 " + gap + " 秒,最短间隔是 " + MIN_INTERVAL_MINUTES
                            + " 分钟(把 cron 调稀一点)");
                }
            }
            previous = next;
            cursor = next;
        }
    }


    /**
     * 算下一次触发时间。
     *
     * @param trigger 触发条件
     * @param from    从哪个时刻往后找
     * @return 下次触发时间;<b>没有下次</b>(一次性任务的时间已经过去)时返回 null
     * @throws BizException 触发条件不合法(20054)
     */
    public Instant nextRunAt(AutomationTriggerVO trigger, Instant from) {
        validate(trigger);
        Instant base = (from == null) ? Instant.now() : from;
        if (TYPE_ONCE.equals(trim(trigger.getType()))) {
            Instant at = parseInstant(trigger.getAt());
            // ⚠️ 一次性任务的时间已经过去了 → 没有下次(前端会显示「调度已结束」)
            return at.isAfter(base) ? at : null;
        }
        ZoneId zone = zoneOf(trigger.getTimezone());
        CronExpression cron = parseCron(trigger.getExpr());
        LocalDateTime cursor = LocalDateTime.ofInstant(base, zone);
        LocalDateTime next = cron.next(cursor);
        return (next == null) ? null : next.atZone(zone).toInstant();
    }

    /**
     * 未来 N 次触发时间(ISO-8601,UTC)—— C-9 用。
     *
     * @param trigger 触发条件
     * @param n       要几次
     * @return 触发时间列表(ISO-8601 文本)
     * @throws BizException 触发条件不合法(20054)
     */
    public List<String> nextRuns(AutomationTriggerVO trigger, int n) {
        validate(trigger);
        int count = Math.max(1, n);
        List<String> out = new ArrayList<>(count);
        if (TYPE_ONCE.equals(trim(trigger.getType()))) {
            Instant at = parseInstant(trigger.getAt());
            out.add(at.toString());
            return out;
        }
        ZoneId zone = zoneOf(trigger.getTimezone());
        CronExpression cron = parseCron(trigger.getExpr());
        LocalDateTime cursor = LocalDateTime.ofInstant(Instant.now(), zone);
        for (int i = 0; i < count; i++) {
            LocalDateTime next = cron.next(cursor);
            if (next == null) {
                break;
            }
            out.add(next.atZone(zone).toInstant().toString());
            cursor = next;
        }
        return out;
    }

    /**
     * 解析 cron 表达式 —— 非法抛业务异常。
     *
     * @param expr cron 表达式(6 段,秒起)
     * @return 解析结果
     * @throws BizException 表达式不合法(20054)
     */
    public CronExpression parseCron(String expr) {
        String cron = trim(expr);
        if (cron.isEmpty()) {
            throw invalid("cron 表达式不能为空");
        }
        if (cron.startsWith("@")) {
            throw invalid("不支持 @daily 这类描述符,cron 必须是 6 段(秒 分 时 日 月 周)");
        }
        try {
            return CronExpression.parse(cron);
        } catch (IllegalArgumentException e) {
            throw invalid("cron 表达式不合法:" + cron + "(" + e.getMessage() + ")");
        }
    }

    /**
     * 解析一次性触发时间 —— 支持 RFC3339 / ISO-8601 带偏移。
     *
     * @param at 时间文本
     * @return 触发时刻
     * @throws BizException 时间不合法(20054)
     */
    public Instant parseInstant(String at) {
        String text = trim(at);
        if (text.isEmpty()) {
            throw invalid("一次性触发时间不能为空");
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException e) {
            // 退化试一次「本地日期时间」(没有偏移量)—— 按 UTC 解释
            try {
                return LocalDateTime.parse(text).toInstant(ZoneOffset.UTC);
            } catch (DateTimeParseException e2) {
                throw invalid("一次性触发时间不合法:" + text + "(要 RFC3339,比如 2026-12-06T09:00:00Z)");
            }
        }
    }

    /**
     * 解析时区 —— 空 = UTC;不认识的时区名抛业务异常。
     *
     * @param timezone IANA 时区名(可空)
     * @return 时区
     * @throws BizException 时区名不合法(20054)
     */
    public ZoneId zoneOf(String timezone) {
        String name = trim(timezone);
        if (name.isEmpty()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(name);
        } catch (RuntimeException e) {
            throw invalid("时区不合法:" + name + "(要 IANA 时区名,比如 Asia/Shanghai)");
        }
    }

    /**
     * 触发类型(cron / once)。
     *
     * @param trigger 触发条件
     * @return 类型;为空时返回空串
     */
    public String typeOf(AutomationTriggerVO trigger) {
        return (trigger == null) ? "" : trim(trigger.getType());
    }

    private void validateCron(AutomationTriggerVO trigger) {
        parseCron(trigger.getExpr());
    }

    private void validateOnce(AutomationTriggerVO trigger) {
        parseInstant(trigger.getAt());
    }
}
