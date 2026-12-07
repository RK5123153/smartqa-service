package com.smartqa.knowledge.support;

import com.smartqa.common.auth.AuthContext;
import com.smartqa.common.auth.AuthPrincipal;

import java.time.Instant;

/**
 * 测试里的「登录态」助手 —— 模拟一个已通过 JWT 校验的请求。
 *
 * <p>⚠️ <b>为什么单测需要它</b>:身份接线之后,上传 / 合并这些方法会从
 * {@link AuthContext} 取上传人(写 {@code user_id} 列),没有身份就直接抛
 * {@code AUTH_REQUIRED}。这些用例直接调 service(不经过 HTTP 过滤器),
 * 所以得自己把身份塞进上下文。
 *
 * <p>⚠️ <b>身份是 ThreadLocal 的</b> —— 每个用例开始时签入、结束时签出,
 * 不签出的话会顺着线程池漏到别的用例上。
 */
public final class KnowledgeAuthTestSupport {

    /** 测试用的用户 ID —— 数字,因为知识库的 user_id 列是 bigint */
    public static final String TEST_USER_ID = "100001";

    private KnowledgeAuthTestSupport() {
    }

    /** 签入一个测试用户 */
    public static void signIn() {
        signInAs(TEST_USER_ID);
    }

    /** 签入一个指定 ID 的测试用户 */
    public static void signInAs(String userId) {
        AuthContext.set(new AuthPrincipal(userId, "tester", "测试员", "jti-test",
                Instant.now(), Instant.now().plusSeconds(3600), false));
    }

    /** 签出(用例结束必须调) */
    public static void signOut() {
        AuthContext.clear();
    }
}
