package com.smartqa.catalog.agent.service;

import com.smartqa.catalog.agent.domain.dos.AiAgentDO;
import com.smartqa.catalog.agent.domain.mapper.AiAgentMapper;
import com.smartqa.catalog.agent.domain.mapper.UserFavoriteMapper;
import com.smartqa.catalog.agent.support.AgentCurrentUser;
import com.smartqa.common.client.ModelCatalog;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 服务间读智能体配置的可见性口径 —— <b>纯单测</b>(mock mapper,不连数据库)。
 *
 * <p>盯的是 {@code GET /internal/catalog/agents/{id}?userId=} 这条路的三种情形：
 * <ol>
 *   <li><b>传了 userId 且这个用户可见</b> → 返详情;</li>
 *   <li><b>传了 userId 但这个用户不可见</b> → {@code 20029}(与「不存在」同码,不泄露存在性);</li>
 *   <li><b>没传 userId</b> → 只判存在(老调用方的行为不变)。</li>
 * </ol>
 *
 * <p>⚠️ 这条路径<b>不能</b>读当前请求的身份:调用方是服务、没有 principal ——
 * 要判的是「参数里那个用户能不能用」,不是「谁在调」。
 */
class AgentInternalAccessTests {

    private static final Long AGENT_ID = 1L;

    @Test
    @DisplayName("传了 userId 且这个用户可见 → 返详情")
    void visibleUserGetsDetail() {
        AgentService service = service(agent("7", false));

        assertNotNull(service.detailForInternal(AGENT_ID, "7"));
    }

    @Test
    @DisplayName("传了 userId 但这个用户不可见 → 20029(不泄露存在性)")
    void invisibleUserGetsNotFound() {
        AgentService service = service(agent("8", false));

        BizException e = assertThrows(BizException.class,
                () -> service.detailForInternal(AGENT_ID, "7"));
        assertEquals(ResponseCodeEnum.AGENT_NOT_FOUND.getErrorCode(), e.getErrorCode());
    }

    @Test
    @DisplayName("没传 userId → 只判存在(别人的智能体也返详情)")
    void withoutUserIdOnlyExistenceMatters() {
        AgentService service = service(agent("8", false));

        assertNotNull(service.detailForInternal(AGENT_ID, null));
        assertNotNull(service.detailForInternal(AGENT_ID, "  "));
    }

    @Test
    @DisplayName("内置智能体对任何 userId 都可见")
    void builtinIsVisibleToEveryone() {
        AgentService service = service(agent(null, true));

        assertNotNull(service.detailForInternal(AGENT_ID, "7"));
    }

    @Test
    @DisplayName("历史无主行(creator 为 null 且非内置)对谁都不可见")
    void unownedLegacyRowIsInvisible() {
        AgentService service = service(agent(null, false));

        BizException e = assertThrows(BizException.class,
                () -> service.detailForInternal(AGENT_ID, "7"));
        assertEquals(ResponseCodeEnum.AGENT_NOT_FOUND.getErrorCode(), e.getErrorCode());
    }

    @Test
    @DisplayName("智能体不存在 → 20029(两种模式都一样)")
    void missingAgentIsNotFound() {
        AiAgentMapper mapper = mock(AiAgentMapper.class);
        when(mapper.selectActiveById(any())).thenReturn(null);
        AgentService service = service(mapper);

        assertEquals(ResponseCodeEnum.AGENT_NOT_FOUND.getErrorCode(),
                assertThrows(BizException.class, () -> service.detailForInternal(AGENT_ID, "7"))
                        .getErrorCode());
        assertEquals(ResponseCodeEnum.AGENT_NOT_FOUND.getErrorCode(),
                assertThrows(BizException.class, () -> service.detailForInternal(AGENT_ID, null))
                        .getErrorCode());
    }

    // ------------------------------------------------------------------
    // 辅助
    // ------------------------------------------------------------------

    private AiAgentDO agent(String creatorUserId, boolean builtin) {
        return AiAgentDO.builder()
                .id(AGENT_ID)
                .code("agent-test-0001")
                .name("测试智能体")
                .isBuiltin(builtin)
                .enabled(true)
                .disabledByMe(false)
                .creatorUserId(creatorUserId)
                .config("{}")
                .build();
    }

    private AgentService service(AiAgentDO row) {
        AiAgentMapper mapper = mock(AiAgentMapper.class);
        when(mapper.selectActiveById(eq(AGENT_ID))).thenReturn(row);
        return service(mapper);
    }

    private AgentService service(AiAgentMapper mapper) {
        return new AgentService(
                mapper,
                mock(UserFavoriteMapper.class),
                mock(ModelCatalog.class),
                new AgentCurrentUser());
    }
}
