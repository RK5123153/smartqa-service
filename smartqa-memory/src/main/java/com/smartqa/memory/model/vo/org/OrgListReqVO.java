package com.smartqa.memory.model.vo.org;

import com.smartqa.common.model.common.BasePageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

/**
 * 组织列表 —— 入参。
 *
 * <p>{@code scope} 三个取值对应前端三个筛选页签:
 * <ul>
 *   <li>{@code all} —— 全部可见组织;</li>
 *   <li>{@code mine} —— 我参与的组织;</li>
 *   <li>{@code shared} —— 别人共享给我的(我是成员,但组织不是我创建的)。</li>
 * </ul>
 *
 * <p>⚠️ <b>没有 {@code @Builder}</b>:父类 {@code current}/{@code size} 会被 Lombok 静默丢掉。
 */
@Data
@NoArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class OrgListReqVO extends BasePageQuery {

    /**
     * 筛选范围:all / mine / shared;为空等价于 all
     */
    private String scope;

    /**
     * 关键字(组织名 / 描述模糊匹配)
     */
    private String keyword;

    /**
     * 操作者用户 ID。
     *
     * <p>⚠️ <b>本项目还没接鉴权</b>(没有 Spring Security、没有全局拦截器),
     * 拿不到「登录的是谁」—— 所以「我是成员吗」这类判定由调用方通过这个字段显式传进来。
     * 接上鉴权后,这个字段应该由服务端从会话里取,而不是从请求体里读。
     */
    private String operatorUserId;
}
