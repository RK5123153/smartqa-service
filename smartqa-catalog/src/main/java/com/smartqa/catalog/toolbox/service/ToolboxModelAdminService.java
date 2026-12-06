package com.smartqa.catalog.toolbox.service;

import com.smartqa.catalog.toolbox.domain.dos.ToolboxModelDO;
import com.smartqa.catalog.toolbox.domain.mapper.ToolboxModelMapper;
import com.smartqa.catalog.toolbox.model.vo.toolbox.CredentialFieldVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.ModelCredentialUpdateReqVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.ModelInfoVO;
import com.smartqa.catalog.toolbox.model.vo.toolbox.ModelSaveReqVO;
import com.smartqa.common.config.ModelCatalogProperties;
import com.smartqa.common.enums.ResponseCodeEnum;
import com.smartqa.common.exception.BizException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 模型管理服务 —— {@code /v13/models/create|update|delete} + {@code /v13/models/credential/update}。
 *
 * <p><b>⚠️ 凭据红线</b>：{@code apiKey} <b>不进 {@code t_ai_model}</b> —— 那张表里不放任何明文密钥。
 * 它走 {@code t_toolbox_credential}（owner_type=model，密文），和 MCP 服务、联网搜索同一套保管逻辑。
 * 出参 {@link ModelInfoVO} 和前端已有的 {@code ModelInfo} 一字不差，<b>没有 apiKey 字段</b>。
 *
 * <p>⚠️ 契约 §8.4 说要给 {@code t_ai_model} 加 {@code api_key} 列 —— 这里<b>刻意没加</b>：
 * 一个「模型清单表」里留一个明文密钥列，和「凭据不得明文落库」的红线直接冲突。
 */
@Service
public class ToolboxModelAdminService {

    /**
     * 凭据字段名：API Key
     */
    public static final String FIELD_API_KEY = "apiKey";
    /**
     * 凭据字段名：应用密钥
     */
    public static final String FIELD_APP_SECRET = "appSecret";
    private static final Logger log = LoggerFactory.getLogger(ToolboxModelAdminService.class);
    private final ToolboxModelMapper mapper;

    private final ToolboxCredentialService credentials;

    private final ModelCatalogProperties catalogProperties;

    public ToolboxModelAdminService(ToolboxModelMapper mapper,
                                    ToolboxCredentialService credentials,
                                    ModelCatalogProperties catalogProperties) {
        this.mapper = mapper;
        this.credentials = credentials;
        this.catalogProperties = catalogProperties;
    }

    /**
     * DO → 出参（<b>没有 apiKey</b>）
     */
    private static ModelInfoVO toVO(ToolboxModelDO row) {
        if (row == null) {
            return null;
        }
        return ModelInfoVO.builder()
                .code(row.getCode())
                .name(row.getName())
                .provider(row.getProvider())
                .description(row.getDescription())
                .webSearch(Boolean.TRUE.equals(row.getWebSearch()))
                .build();
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 新建一个模型。
     *
     * @return 新建好的模型（<b>不含 apiKey</b>）
     */
    public ModelInfoVO create(ModelSaveReqVO req) {
        String code = trimToNull(req.getCode());
        String name = trimToNull(req.getName());
        if (code == null || name == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_EMPTY);
        }
        if (mapper.countByCode(code) > 0) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_DUPLICATED);
        }
        String provider = trimToNull(req.getProvider());
        if (provider == null) {
            throw new BizException(ResponseCodeEnum.ENGINE_CONFIG_INVALID.getErrorCode(), "provider 不能为空");
        }
        mapper.insertRow(ToolboxModelDO.builder()
                .code(code)
                .name(name)
                .provider(provider)
                .description(req.getDescription())
                .webSearch(Boolean.TRUE.equals(req.getWebSearch()))
                .sortNo(0)
                .enabled(true)
                .baseUrl(trimToNull(req.getBaseUrl()))
                .build());

        // ⚠️ 密钥单独走凭据表 —— 模型表里不留明文
        writeSecret(code, FIELD_API_KEY, req.getApiKey());

        log.info("[toolbox-model] 新建模型: {}", code);
        return toVO(mapper.selectByCode(code));
    }

    /**
     * 改一个模型 —— 「传了才改」。
     *
     * @return 改完后的模型
     */
    public ModelInfoVO update(ModelSaveReqVO req) {
        String code = trimToNull(req.getCode());
        if (code == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_EMPTY);
        }
        ToolboxModelDO existing = mapper.selectByCode(code);
        if (existing == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND.getErrorCode(), "模型不存在:" + code);
        }
        mapper.updateByCode(ToolboxModelDO.builder()
                .code(code)
                .name(trimToNull(req.getName()))
                .provider(trimToNull(req.getProvider()))
                .description(req.getDescription())
                .webSearch(req.getWebSearch())
                .enabled(req.getEnabled())
                .baseUrl(trimToNull(req.getBaseUrl()))
                .build());
        writeSecret(code, FIELD_API_KEY, req.getApiKey());
        return toVO(mapper.selectByCode(code));
    }

    /**
     * 删一个模型。
     *
     * <p>⚠️ {@code t_ai_model} 没有 {@code deleted} 列，所以这里是<b>物理删除</b>。
     * 被引用的模型（当前默认模型）不删 —— 删了整站聊天就没默认模型了。
     *
     * @return true = 删掉了
     */
    public boolean delete(String code) {
        String key = trimToNull(code);
        if (key == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_EMPTY);
        }
        ToolboxModelDO existing = mapper.selectByCode(key);
        if (existing == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND.getErrorCode(), "模型不存在:" + key);
        }
        String defaultModel = catalogProperties.resolveDefaultModel();
        if (defaultModel != null && defaultModel.equalsIgnoreCase(key)) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CANT_DELETE.getErrorCode(),
                    "这是当前的默认模型，删不掉");
        }
        boolean deleted = mapper.deleteByCode(key) > 0;
        if (deleted) {
            // 凭据一起清掉 —— 模型没了，密钥留着也没用
            credentials.delete(ToolboxCredentialService.OWNER_MODEL, key, FIELD_API_KEY);
            credentials.delete(ToolboxCredentialService.OWNER_MODEL, key, FIELD_APP_SECRET);
            log.info("[toolbox-model] 删除模型: {}", key);
        }
        return deleted;
    }

    /**
     * 写模型凭据（独立子资源）。
     *
     * @return 每个字段的状态 —— 只有 configured 和掩码
     */
    public Map<String, CredentialFieldVO> updateCredential(ModelCredentialUpdateReqVO req) {
        String code = trimToNull(req.getCode());
        if (code == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_NAME_EMPTY);
        }
        if (mapper.selectByCode(code) == null) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_SERVICE_NOT_FOUND.getErrorCode(), "模型不存在:" + code);
        }
        if (req.getBody() == null || req.getBody().isEmpty()) {
            throw new BizException(ResponseCodeEnum.TOOLBOX_CREDENTIAL_NOT_CONFIGURED);
        }
        return credentials.upsert(ToolboxCredentialService.OWNER_MODEL, code, req.getBody());
    }

    /**
     * 查模型凭据状态（只给 configured / masked）。
     */
    public Map<String, CredentialFieldVO> credentialStatus(String code) {
        List<String> known = List.of(FIELD_API_KEY, FIELD_APP_SECRET);
        return credentials.status(ToolboxCredentialService.OWNER_MODEL, code, known);
    }

    /**
     * 写一个密钥字段（非空才写）
     */
    private void writeSecret(String code, String field, String plain) {
        if (plain == null || plain.isBlank()) {
            return;
        }
        Map<String, String> body = new LinkedHashMap<>();
        body.put(field, plain);
        credentials.upsert(ToolboxCredentialService.OWNER_MODEL, code, body);
    }
}
