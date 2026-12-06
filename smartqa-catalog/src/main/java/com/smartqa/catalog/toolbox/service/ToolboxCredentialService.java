package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.domain.dos.ToolboxCredentialDO;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxCredentialMapper;
import com.smartqa.catalog.toolbox.model.vo.toolbox.CredentialFieldVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * 凭据保管服务 —— 照搬 WeKnora 的 credential_vault 规则。
 *
 * <p><b>三条铁律</b>：
 * <ol>
 *   <li>写入即加密（{@link ToolboxSecretCipher}），库里没有明文；</li>
 *   <li>读取只给 {@code {configured, masked}}，<b>永远不给明文</b>；</li>
 *   <li>凭据是<b>独立子资源</b>，不挂在主表的一个字段上。</li>
 * </ol>
 *
 * <p>唯一能拿到明文的地方是 {@link #reveal(String, String, String)} —— 它只给服务端内部用
 * （比如探测时拼认证头），<b>没有任何接口</b>会调它再往外返。
 */
@Service
public class ToolboxCredentialService {

    /**
     * 属主类型：MCP 服务
     */
    public static final String OWNER_MCP_SERVICE = "mcp_service";
    /**
     * 属主类型：引擎配置
     */
    public static final String OWNER_ENGINE = "engine";
    /**
     * 属主类型：联网搜索供应商
     */
    public static final String OWNER_WEB_SEARCH = "web_search";
    /**
     * 属主类型：模型
     */
    public static final String OWNER_MODEL = "model";
    private static final Logger log = LoggerFactory.getLogger(ToolboxCredentialService.class);
    private final ToolboxCredentialMapper mapper;

    private final ToolboxSecretCipher cipher;

    public ToolboxCredentialService(ToolboxCredentialMapper mapper, ToolboxSecretCipher cipher) {
        this.mapper = mapper;
        this.cipher = cipher;
    }

    /**
     * 查某属主的凭据状态 —— 出参只有「配没配」和掩码。
     *
     * @param ownerType   属主类型
     * @param ownerId     属主 ID
     * @param knownFields 这个资源「声明」了哪些凭据字段（即使还没配也要出现在结果里）
     * @return 字段名 → {configured, masked}
     */
    public Map<String, CredentialFieldVO> status(String ownerType, String ownerId,
                                                 Collection<String> knownFields) {
        Map<String, CredentialFieldVO> out = new LinkedHashMap<>();
        if (knownFields != null) {
            for (String field : knownFields) {
                if (field != null && !field.isBlank()) {
                    out.put(field, CredentialFieldVO.builder().configured(false).build());
                }
            }
        }
        for (ToolboxCredentialDO row : mapper.listByOwner(ownerType, ownerId)) {
            out.put(row.getFieldName(), CredentialFieldVO.builder()
                    .configured(Boolean.TRUE.equals(row.getConfigured()))
                    .masked(maskOf(row))
                    .build());
        }
        return out;
    }

    /**
     * 写入 / 覆盖凭据 —— 入参是明文，落库的是密文。
     *
     * @param ownerType 属主类型
     * @param ownerId   属主 ID
     * @param body      字段名 → 明文
     * @return 写完之后的状态（掩码 + configured）
     */
    public Map<String, CredentialFieldVO> upsert(String ownerType, String ownerId,
                                                 Map<String, String> body) {
        Map<String, CredentialFieldVO> out = new LinkedHashMap<>();
        if (body == null || body.isEmpty()) {
            return out;
        }
        for (Map.Entry<String, String> entry : body.entrySet()) {
            String field = entry.getKey();
            String plain = entry.getValue();
            if (field == null || field.isBlank()) {
                continue;
            }
            if (plain == null || plain.isEmpty()) {
                // 空值 = 「把这个字段清掉」，不写进库里
                mapper.softDelete(ownerType, ownerId, field);
                out.put(field, CredentialFieldVO.builder().configured(false).build());
                continue;
            }
            mapper.upsert(ToolboxCredentialDO.builder()
                    .ownerType(ownerType)
                    .ownerId(ownerId)
                    .fieldName(field)
                    .secretCipher(cipher.encrypt(plain))
                    .configured(true)
                    .build());
            out.put(field, CredentialFieldVO.builder()
                    .configured(true)
                    .masked(ToolboxSecretCipher.mask(plain))
                    .build());
        }
        return out;
    }

    /**
     * 删掉一个凭据字段。
     *
     * @return 真的删掉了返回 true
     */
    public boolean delete(String ownerType, String ownerId, String field) {
        if (field == null || field.isBlank()) {
            return false;
        }
        return mapper.softDelete(ownerType, ownerId, field) > 0;
    }

    /**
     * 取出明文 —— <b>只给服务端内部用</b>（探测时拼认证头），任何接口都不许把它返出去。
     *
     * @return 明文；没配 / 解不开返回 empty
     */
    public Optional<String> reveal(String ownerType, String ownerId, String field) {
        if (field == null || field.isBlank()) {
            return Optional.empty();
        }
        ToolboxCredentialDO row = mapper.selectByField(ownerType, ownerId, field);
        if (row == null || !Boolean.TRUE.equals(row.getConfigured())) {
            return Optional.empty();
        }
        return Optional.ofNullable(cipher.decrypt(row.getSecretCipher()));
    }

    /**
     * 列出某属主已经配了的字段名（不含值）。
     */
    public List<String> configuredFields(String ownerType, String ownerId) {
        return mapper.listByOwner(ownerType, ownerId).stream()
                .filter(row -> Boolean.TRUE.equals(row.getConfigured()))
                .map(ToolboxCredentialDO::getFieldName)
                .toList();
    }

    /**
     * 掩码 —— 密文解不开时（比如换了密钥）就退化成 null，别把异常抖给前端。
     */
    private String maskOf(ToolboxCredentialDO row) {
        String plain = cipher.decrypt(row.getSecretCipher());
        if (plain == null) {
            log.warn("[toolbox-credential] 凭据 {}/{} 的密文解不开,掩码给 null",
                    row.getOwnerType(), row.getFieldName());
            return null;
        }
        return ToolboxSecretCipher.mask(plain);
    }
}
