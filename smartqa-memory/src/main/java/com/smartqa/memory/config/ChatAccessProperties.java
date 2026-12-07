package com.smartqa.memory.config;

import java.util.LinkedHashSet;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 会话访问口径的配置 —— 「谁能看见无主的 legacy 会话」。
 *
 * <p>⚠️ <b>默认空 = 谁都看不见</b>(fail-closed)。那些 {@code t_chat.user_id IS NULL} 的历史行
 * 在接鉴权之前是「谁都能看」的,接上之后必须显式决定归属:要么用一次性脚本回填
 * (见 {@code tools/backfill/t_chat_user_id_backfill.sql}),要么把运维账号列进来。
 */
@Component
@ConfigurationProperties(prefix = "app.chat-access")
public class ChatAccessProperties {

    /**
     * 运维账号的 user_id —— 只有它们能看见 / 操作「无主」的 legacy 会话。
     *
     * <p>⚠️ 这里的 user_id 是 {@code t_chat.user_id} 的形态(bigint),和 {@code t_user.id} 是同一串字符。
     */
    private Set<Long> legacyAdminUserIds = new LinkedHashSet<>();

    public Set<Long> getLegacyAdminUserIds() {
        return legacyAdminUserIds;
    }

    public void setLegacyAdminUserIds(Set<Long> legacyAdminUserIds) {
        this.legacyAdminUserIds = (legacyAdminUserIds == null)
                ? new LinkedHashSet<>()
                : new LinkedHashSet<>(legacyAdminUserIds);
    }
}
