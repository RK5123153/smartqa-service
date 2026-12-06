package com.smartqa.memory.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.memory.domain.dos.ApiKeyDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 平台 API 密钥 Mapper —— 对应表 {@code t_api_key}。
 *
 * <p>🔴 <b>表里只有哈希,没有明文</b>:{@code key_hash} 存的是 SHA-256 十六进制。
 * 校验密钥时是「拿传入的明文算一次哈希,再去表里找」—— 不是解密。
 */
public interface ApiKeyMapper extends BaseMapper<ApiKeyDO> {

    /**
     * 密钥列表 —— <b>只返回掩码所需的信息</b>(明文本来就不在表里)。
     *
     * @param scopeType 作用域过滤(tenant / platform);为空则两个都列
     */
    @Select("""
            SELECT id, scope_type, name, key_prefix, key_hash, full_access,
                   knowledge_base_ids::text AS knowledge_base_ids,
                   capabilities::text AS capabilities,
                   last_used_at, expires_at, owner_user_id, deleted, create_time, update_time
              FROM t_api_key
             WHERE deleted = false
               AND (CAST(#{scopeType} AS text) IS NULL OR scope_type = CAST(#{scopeType} AS text))
             ORDER BY id DESC
            """)
    List<ApiKeyDO> listApiKeys(@Param("scopeType") String scopeType);

    /**
     * 按 ID 查一把密钥。
     */
    @Select("""
            SELECT id, scope_type, name, key_prefix, key_hash, full_access,
                   knowledge_base_ids::text AS knowledge_base_ids,
                   capabilities::text AS capabilities,
                   last_used_at, expires_at, owner_user_id, deleted, create_time, update_time
              FROM t_api_key
             WHERE id = #{id} AND deleted = false
            """)
    ApiKeyDO selectById(@Param("id") Long id);

    /**
     * 按哈希查密钥 —— 校验密钥时用。
     */
    @Select("""
            SELECT id, scope_type, name, key_prefix, key_hash, full_access,
                   knowledge_base_ids::text AS knowledge_base_ids,
                   capabilities::text AS capabilities,
                   last_used_at, expires_at, owner_user_id, deleted, create_time, update_time
              FROM t_api_key
             WHERE key_hash = CAST(#{keyHash} AS text) AND deleted = false
             LIMIT 1
            """)
    ApiKeyDO selectByHash(@Param("keyHash") String keyHash);

    /**
     * 插入一把密钥 —— <b>只写哈希,不写明文</b>。
     */
    @Insert("""
            INSERT INTO t_api_key
                   (scope_type, name, key_prefix, key_hash, full_access,
                    knowledge_base_ids, capabilities, last_used_at, expires_at,
                    owner_user_id, deleted, create_time, update_time)
            VALUES (#{scopeType}, #{name}, #{keyPrefix}, #{keyHash}, #{fullAccess},
                    CAST(#{knowledgeBaseIds} AS jsonb), CAST(#{capabilities} AS jsonb),
                    CAST(#{lastUsedAt} AS timestamptz), CAST(#{expiresAt} AS timestamptz),
                    #{ownerUserId}, false, now(), now())
            """)
    int insertApiKey(ApiKeyDO apiKey);

    /**
     * 局部更新密钥 —— <b>不动 key_hash</b>(哈希是不可变的凭据指纹)。
     */
    @Update("""
            UPDATE t_api_key
               SET name        = COALESCE(#{name}, name),
                   full_access = COALESCE(#{fullAccess}, full_access),
                   knowledge_base_ids = COALESCE(CAST(#{knowledgeBaseIds} AS jsonb), knowledge_base_ids),
                   capabilities = COALESCE(CAST(#{capabilities} AS jsonb), capabilities),
                   expires_at  = COALESCE(CAST(#{expiresAt} AS timestamptz), expires_at),
                   update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int updateApiKey(ApiKeyDO apiKey);

    /**
     * 吊销密钥(软删)。
     */
    @Update("""
            UPDATE t_api_key
               SET deleted = true, update_time = now()
             WHERE id = #{id} AND deleted = false
            """)
    int revokeById(@Param("id") Long id);

    /**
     * 记一次「用过」—— 只更新时间戳,不碰任何凭据字段。
     */
    @Update("""
            UPDATE t_api_key SET last_used_at = now()
             WHERE id = #{id} AND deleted = false
            """)
    int touchLastUsed(@Param("id") Long id);
}
