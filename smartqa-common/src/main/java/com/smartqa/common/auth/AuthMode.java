package com.smartqa.common.auth;

/**
 * 鉴权模式 —— <b>分阶段上线</b>用的开关(配置项 {@code smartqa.auth.mode})。
 *
 * <ul>
 *   <li>{@link #SHADOW} —— <b>只解析不拦截</b>:带了 token 就把身份填进 {@link AuthContext},
 *       没带 / 解析失败都照常放行。各模块「身份接线」期间用它:业务代码可以先改成从
 *       AuthContext 取身份,前端还没带 token 也不会全线 401。</li>
 *   <li>{@link #ENFORCED} —— <b>真拦</b>:没带 token / token 无效 / 已吊销 → 401;
 *       初始密码没改 → 403(改密类端点除外)。</li>
 * </ul>
 *
 * <p>⚠️ <b>{@code SHADOW} 是过渡态,不是长期开关</b>:各模块接线完成、前端带上 token 之后,
 * 要把模式切到 {@code ENFORCED} 并<b>删掉 shadow 分支</b>(T23),否则「以为有鉴权、其实谁都能进」。
 */
public enum AuthMode {

    /** 只解析 token 填上下文,绝不拦请求(迁移期) */
    SHADOW,

    /** 缺 token / token 无效就 401,初始密码未改就 403 */
    ENFORCED
}
