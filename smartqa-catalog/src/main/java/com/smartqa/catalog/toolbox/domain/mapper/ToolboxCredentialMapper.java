package com.smartqa.catalog.toolbox.domain.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.smartqa.catalog.toolbox.domain.dos.ToolboxCredentialDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 凭据 Mapper —— 对应表 {@code t_toolbox_credential}。
 *
 * <p>⚠️ 本表<b>只存密文</b>（{@code secret_cipher}）—— 明文在进库前就被 AES-GCM 加密了。
 */
public interface ToolboxCredentialMapper extends BaseMapper<ToolboxCredentialDO> {

    /**
     * 列出某个属主的所有凭据
     */
    @Select("""
            SELECT * FROM t_toolbox_credential
             WHERE owner_type = #{ownerType} AND owner_id = #{ownerId} AND deleted = false
             ORDER BY field_name
            """)
    List<ToolboxCredentialDO> listByOwner(@Param("ownerType") String ownerType,
                                          @Param("ownerId") String ownerId);

    /**
     * 按 (属主, 字段) 查一行
     */
    @Select("""
            SELECT * FROM t_toolbox_credential
             WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}
               AND field_name = #{fieldName} AND deleted = false
            """)
    ToolboxCredentialDO selectByField(@Param("ownerType") String ownerType,
                                      @Param("ownerId") String ownerId,
                                      @Param("fieldName") String fieldName);

    /**
     * 写入 / 覆盖一个凭据字段。
     *
     * <p>⚠️ 唯一索引是<b>部分索引</b>（{@code WHERE deleted = false}），
     * 所以 ON CONFLICT 的冲突目标必须<b>带上同样的谓词</b>，否则 PG 报
     * {@code ON CONFLICT does not support partial unique indexes as arbiters}。
     */
    @Insert("""
            INSERT INTO t_toolbox_credential
                (owner_type, owner_id, field_name, secret_cipher, configured, deleted, create_time, update_time)
            VALUES
                (#{ownerType}, #{ownerId}, #{fieldName}, #{secretCipher}, #{configured}, false,
                 CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON CONFLICT (owner_type, owner_id, field_name) WHERE deleted = false
            DO UPDATE SET secret_cipher = EXCLUDED.secret_cipher,
                          configured    = EXCLUDED.configured,
                          update_time   = CURRENT_TIMESTAMP
            """)
    int upsert(ToolboxCredentialDO row);

    /**
     * 逻辑删除一个凭据字段
     */
    @Update("""
            UPDATE t_toolbox_credential
               SET deleted = true, update_time = CURRENT_TIMESTAMP
             WHERE owner_type = #{ownerType} AND owner_id = #{ownerId}
               AND field_name = #{fieldName} AND deleted = false
            """)
    int softDelete(@Param("ownerType") String ownerType,
                   @Param("ownerId") String ownerId,
                   @Param("fieldName") String fieldName);
}
