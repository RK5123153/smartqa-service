package com.smartqa.catalog.toolbox.model.vo.toolbox;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 解析引擎的连接配置 —— 既是入参也是出参。
 *
 * <p>⚠️ {@code mineruApiKey} / {@code mineruServerApiKey} / {@code paddleocrVlCloudToken}
 * 是秘密：写库前挪进凭据表，返回时只给掩码。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class ParserEngineConfigVO {

    /**
     * docreader 地址
     */
    private String docreaderAddr;

    /**
     * docreader 传输：grpc / http
     */
    private String docreaderTransport;

    private String mineruEndpoint;

    /**
     * 🔒 MinerU API Key
     */
    private String mineruApiKey;

    /**
     * 🔒 MinerU 服务端 API Key
     */
    private String mineruServerApiKey;

    /**
     * 档位：flash / basic / standard / advanced
     */
    private String mineruTier;

    private String mineruModel;

    /**
     * 力度：medium / high
     */
    private String mineruEffort;

    private String mineruVlmServerUrl;

    private Boolean mineruEnableFormula;

    private Boolean mineruEnableTable;

    /**
     * 解析方式：auto / ocr / txt
     */
    private String mineruParseMethod;

    private Boolean mineruEnableOcr;

    private String mineruLanguage;

    private String mineruCloudModel;

    private Boolean mineruCloudEnableFormula;

    private Boolean mineruCloudEnableTable;

    private Boolean mineruCloudEnableOcr;

    private String mineruCloudLanguage;

    private String paddleocrVlEndpoint;

    private Boolean paddleocrVlUseSealRecognition;

    private Boolean paddleocrVlUseChartRecognition;

    /**
     * 🔒 PaddleOCR-VL 云端 Token
     */
    private String paddleocrVlCloudToken;

    private String paddleocrVlCloudModel;

    private Boolean paddleocrVlCloudUseSealRecognition;

    private Boolean paddleocrVlCloudUseChartRecognition;
}
