## 请求 / 响应字段速查（VO 字典）

> **生成方式**：从 18 个新 Controller 的源码抽取 VO 类字段（`@Data` 字段 + `record` 组件），**不是手抄**。
> **时间字段**序列化后是 ISO-8601 字符串（后端 `java.time.Instant`），如 `2026-12-06T02:29:11Z`。
> **完整错误码段 / 包路径 / 表结构**见 `docs/api/BACKFILL-CONTRACT.md`。

---

## 0. 通用约定

### 0.1 响应信封（**一个字都不要改**）

```jsonc
// 单对象 / 数组
{ "success": true, "message": null, "errorCode": null, "data": { } }
// 页码分页 —— 分页字段在信封顶层,不在 data 里
{ "success": true, "message": null, "errorCode": null,
  "data": [ ], "total": 0, "size": 10, "current": 1, "pages": 0 }
// 游标分页(只有审计日志用)
{ "success": true, "data": [ ], "size": 10, "hasMore": false, "nextCursor": null }
```

- 成功时 `success=true`、`errorCode=null`；**失败不走信封**，返回 `{timestamp,status,error,message,path,errorCode}`，前端读 `message`。
- `pages` 一条都没有时是 **0**（不是 1）。

### 0.2 方法与路径

- 统一 `POST /v13/<资源>/<动作>`；只有「下载二进制」「读单条」「树形结构」用 GET。
- 前端**带不带 `/api` 前缀都能通** —— 网关的 `RewritePath` 会剥掉 `/api`。

### 0.3 404 判别法（实测有效）

| 404 响应体 | 含义 |
|---|---|
| **带 `requestId` + `exception`** | **网关没命中路由** → 路径写错了 |
| **不带 `requestId`**（`No static resource xxx.`） | **路由已通、请求已到目标服务**，只是该端点不存在 |

### 0.4 时间与布尔

- 时间字段是 **ISO-8601 字符串**（后端 `java.time.Instant`），如 `2026-12-06T02:29:11Z`。
- 布尔是 JSON 原生 `true` / `false`。

## 智能体

- **实现者**：impl-agents · **模块**：smartqa-catalog
- **前缀**：`/v13/agent/**`
- **端点数**：13

### 接口表

| # | 方法 | 路径 | 说明 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|---|
| 1 | `POST` | `/v13/agent/list` | 智能体列表 | — | `PageResponse<AgentVO>` | — |
| 2 | `POST` | `/v13/agent/detail` | 智能体详情 | AgentIdReqVO | `Response<AgentDetailVO>` | `20029` |
| 3 | `POST` | `/v13/agent/create` | 新建智能体 | AgentCreateReqVO | `Response<AgentDetailVO>` | `20030`、`20031`、`20035`、`20036` |
| 4 | `POST` | `/v13/agent/update` | 编辑智能体 | AgentUpdateReqVO | `Response<AgentDetailVO>` | `20029`、`20031`、`20033`、`20035` |
| 5 | `POST` | `/v13/agent/delete` | 删除智能体 | AgentIdReqVO | `Response<Boolean>` | `20029`、`20032` |
| 6 | `POST` | `/v13/agent/copy` | 复制智能体 | AgentIdReqVO | `Response<AgentDetailVO>` | `20029` |
| 7 | `POST` | `/v13/agent/toggle` | 启用/停用智能体 | AgentToggleReqVO | `Response<AgentVO>` | `20029` |
| 8 | `POST` | `/v13/agent/favorite/list` | 收藏列表 | — | `Response<List<Long>>` | — |
| 9 | `POST` | `/v13/agent/favorite/toggle` | 收藏/取消收藏 | AgentFavoriteToggleReqVO | `Response<Boolean>` | `20039` |
| 10 | `GET` | `/v13/agent/placeholders` | 占位符目录 | — | `Response<PlaceholderVO>` | — |
| 11 | `GET` | `/v13/agent/type-presets` | 类型预设 | — | `Response<List<TypePresetVO>>` | — |
| 12 | `GET` | `/v13/agent/tools` | 工具目录 | — | `Response<AgentToolCatalogVO>` | — |
| 13 | `POST` | `/v13/agent/suggested-questions` | 推荐问题 | SuggestedQuestionReqVO | `Response<List<SuggestedQuestionVO>>` | `20029` |

### VO 字典

**`AgentCreateReqVO`**

| 字段 | 类型 |
|---|---|
| `name` | `String` |
| `description` | `String` |
| `avatar` | `String` |
| `config` | `AgentConfigVO` |

**`AgentDetailVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `code` | `String` |
| `name` | `String` |
| `description` | `String` |
| `avatar` | `String` |
| `isBuiltin` | `Boolean` |
| `enabled` | `Boolean` |
| `disabledByMe` | `Boolean` |
| `modelId` | `String` |
| `agentMode` | `String` |
| `webSearchEnabled` | `Boolean` |
| `kbSelectionMode` | `String` |
| `knowledgeBases` | `List<String>` |
| `multiTurnEnabled` | `Boolean` |
| `mcpSelectionMode` | `String` |
| `mcpServices` | `List<String>` |
| `skillsSelectionMode` | `String` |
| `selectedSkills` | `List<String>` |
| `creatorName` | `String` |
| `lastUsedAt` | `Instant` |
| `createTime` | `Instant` |
| `updateTime` | `Instant` |
| `config` | `AgentConfigVO` |

**`AgentFavoriteToggleReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `favorite` | `Boolean` |

**`AgentIdReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |

**`AgentToggleReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `disabled` | `Boolean` |

**`AgentToolCatalogVO`**

| 字段 | 类型 |
|---|---|
| `tools` | `List<AgentToolVO>` |
| `defaultTools` | `List<String>` |
| `switchManagedTools` | `List<String>` |

**`AgentUpdateReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `name` | `String` |
| `description` | `String` |
| `avatar` | `String` |
| `config` | `AgentConfigVO` |

**`AgentVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `code` | `String` |
| `name` | `String` |
| `description` | `String` |
| `avatar` | `String` |
| `isBuiltin` | `Boolean` |
| `enabled` | `Boolean` |
| `disabledByMe` | `Boolean` |
| `modelId` | `String` |
| `agentMode` | `String` |
| `webSearchEnabled` | `Boolean` |
| `kbSelectionMode` | `String` |
| `knowledgeBases` | `List<String>` |
| `multiTurnEnabled` | `Boolean` |
| `mcpSelectionMode` | `String` |
| `mcpServices` | `List<String>` |
| `skillsSelectionMode` | `String` |
| `selectedSkills` | `List<String>` |
| `creatorName` | `String` |
| `lastUsedAt` | `Instant` |
| `createTime` | `Instant` |
| `updateTime` | `Instant` |

**`PlaceholderVO`**

| 字段 | 类型 |
|---|---|
| `all` | `List<PlaceholderItemVO>` |
| `systemPrompt` | `List<PlaceholderItemVO>` |
| `agentSystemPrompt` | `List<PlaceholderItemVO>` |
| `contextTemplate` | `List<PlaceholderItemVO>` |
| `rewriteSystemPrompt` | `List<PlaceholderItemVO>` |
| `rewritePrompt` | `List<PlaceholderItemVO>` |
| `fallbackPrompt` | `List<PlaceholderItemVO>` |

**`SuggestedQuestionReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `knowledgeBaseIds` | `List<String>` |
| `knowledgeIds` | `List<String>` |
| `limit` | `Integer` |

---

## 工具箱与引擎配置

- **实现者**：impl-toolbox · **模块**：smartqa-catalog
- **前缀**：`/v13/toolbox/**` · `/v13/engine/**` · `/v13/models/**`
- **端点数**：63

### 接口表

| # | 方法 | 路径 | 说明 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|---|
| 1 | `GET` | `/v13/toolbox/browser/status` | 浏览器连接状态 | — | `Response<Map<String, Object>>` | — |
| 2 | `GET` | `/v13/engine/ollama/status` | Ollama 状态 | — | `Response<OllamaStatusVO>` | — |
| 3 | `POST` | `/v13/engine/ollama/model/list` | Ollama 已装模型 | — | `Response<List<OllamaModelVO>>` | — |
| 4 | `POST` | `/v13/engine/ollama/model/check` | 检查 Ollama 模型 | OllamaModelCheckReqVO | `Response<Map<String, Boolean>>` | — |
| 5 | `POST` | `/v13/engine/ollama/model/download` | 下载 Ollama 模型 | OllamaDownloadReqVO | `Response<DownloadTaskVO>` | — |
| 6 | `GET` | `/v13/engine/ollama/download/progress` | Ollama 下载进度 | query 参数 | `Response<DownloadTaskVO>` | — |
| 7 | `POST` | `/v13/engine/ollama/download/task/list` | Ollama 下载任务列表 | — | `Response<List<DownloadTaskVO>>` | — |
| 8 | `GET` | `/v13/engine/vector-store/types` | 向量库引擎类型 | — | `Response<List<VectorStoreTypeInfoVO>>` | — |
| 9 | `POST` | `/v13/engine/vector-store/list` | 向量库实体列表 | — | `Response<List<VectorStoreEntityVO>>` | — |
| 10 | `POST` | `/v13/engine/vector-store/create` | 新建向量库实体 | EngineSaveReqVO | `Response<VectorStoreEntityVO>` | — |
| 11 | `POST` | `/v13/engine/vector-store/update` | 修改向量库实体 | EngineSaveReqVO | `Response<VectorStoreEntityVO>` | — |
| 12 | `POST` | `/v13/engine/vector-store/delete` | 删除向量库实体 | EngineIdReqVO | `Response<Boolean>` | — |
| 13 | `POST` | `/v13/engine/vector-store/test` | 向量库连通性测试 | EngineTestReqVO | `Response<EngineTestResultVO>` | — |
| 14 | `GET` | `/v13/engine/parser/list` | 解析引擎列表 | — | `Response<Map<String, Object>>` | — |
| 15 | `GET` | `/v13/engine/parser/config` | 解析引擎配置 | — | `Response<ParserEngineConfigVO>` | — |
| 16 | `POST` | `/v13/engine/parser/config/update` | 保存解析引擎配置 | ParserEngineConfigVO | `Response<ParserEngineConfigVO>` | — |
| 17 | `POST` | `/v13/engine/parser/check` | 解析引擎可用性检查 | ParserEngineConfigVO | `Response<Map<String, Object>>` | — |
| 18 | `POST` | `/v13/engine/parser/reconnect` | 重连 docreader | ParserReconnectReqVO | `Response<Map<String, Object>>` | — |
| 19 | `POST` | `/v13/engine/storage/list` | 存储后端列表 | — | `Response<Map<String, Object>>` | — |
| 20 | `GET` | `/v13/engine/storage/types` | 存储后端类型 | — | `Response<List<String>>` | — |
| 21 | `POST` | `/v13/engine/storage/create` | 新建存储后端 | StorageBackendSaveReqVO | `Response<StorageBackendVO>` | — |
| 22 | `POST` | `/v13/engine/storage/update` | 修改存储后端 | StorageBackendSaveReqVO | `Response<StorageBackendVO>` | — |
| 23 | `POST` | `/v13/engine/storage/delete` | 删除存储后端 | EngineIdReqVO | `Response<Boolean>` | — |
| 24 | `POST` | `/v13/engine/storage/set-default` | 设默认存储后端 | EngineIdReqVO | `Response<Boolean>` | — |
| 25 | `POST` | `/v13/engine/storage/test` | 存储后端连通性测试 | EngineTestReqVO | `Response<EngineTestResultVO>` | — |
| 26 | `POST` | `/v13/engine/sandbox/config/list` | 沙箱配置列表 | — | `Response<Map<String, Object>>` | — |
| 27 | `POST` | `/v13/engine/sandbox/config/create` | 新建沙箱配置 | SandboxConfigSaveReqVO | `Response<SandboxConfigRecordVO>` | — |
| 28 | `POST` | `/v13/engine/sandbox/config/update` | 修改沙箱配置 | SandboxConfigSaveReqVO | `Response<SandboxConfigRecordVO>` | — |
| 29 | `POST` | `/v13/engine/sandbox/config/delete` | 删除沙箱配置 | EngineIdReqVO | `Response<Boolean>` | — |
| 30 | `GET` | `/v13/engine/sandbox/config/inventory` | 沙箱库存 | query 参数 | `Response<Map<String, Object>>` | — |
| 31 | `POST` | `/v13/engine/sandbox/check` | 沙箱探活 | SandboxCheckReqVO | `Response<Map<String, Object>>` | — |
| 32 | `POST` | `/v13/engine/sandbox/template/query` | 沙箱模板查询 | SandboxCheckReqVO | `Response<Map<String, Object>>` | — |
| 33 | `POST` | `/v13/engine/web-search/list` | 联网搜索供应商列表 | — | `Response<List<WebSearchProviderVO>>` | — |
| 34 | `GET` | `/v13/engine/web-search/types` | 联网搜索供应商类型 | — | `Response<List<WebSearchProviderTypeInfoVO>>` | — |
| 35 | `POST` | `/v13/engine/web-search/create` | 新建联网搜索供应商 | WebSearchProviderSaveReqVO | `Response<WebSearchProviderVO>` | — |
| 36 | `POST` | `/v13/engine/web-search/update` | 修改联网搜索供应商 | WebSearchProviderSaveReqVO | `Response<WebSearchProviderVO>` | — |
| 37 | `POST` | `/v13/engine/web-search/patch` | 修改联网搜索供应商展示属性 | WebSearchProviderPatchReqVO | `Response<WebSearchProviderVO>` | — |
| 38 | `POST` | `/v13/engine/web-search/delete` | 删除联网搜索供应商 | EngineIdReqVO | `Response<Boolean>` | — |
| 39 | `POST` | `/v13/engine/web-search/test` | 联网搜索连通性测试 | EngineTestReqVO | `Response<EngineTestResultVO>` | — |
| 40 | `POST` | `/v13/toolbox/mcp-service/list` | MCP 服务列表 | — | `Response<List<McpServiceVO>>` | — |
| 41 | `POST` | `/v13/toolbox/mcp-service/detail` | MCP 服务详情 | McpServiceIdReqVO | `Response<McpServiceVO>` | `20070` |
| 42 | `POST` | `/v13/toolbox/mcp-service/create` | 新建 MCP 服务 | McpServiceSaveReqVO | `Response<McpServiceVO>` | `20071`、`20072` |
| 43 | `POST` | `/v13/toolbox/mcp-service/update` | 修改 MCP 服务 | McpServiceSaveReqVO | `Response<McpServiceVO>` | `20070`、`20072` |
| 44 | `POST` | `/v13/toolbox/mcp-service/delete` | 删除 MCP 服务 | McpServiceIdReqVO | `Response<Boolean>` | `20070`、`20077` |
| 45 | `POST` | `/v13/toolbox/mcp-service/test` | MCP 服务连通性测试 | McpServiceTestReqVO | `Response<McpTestResultVO>` | `20073`、`20074`、`20076` |
| 46 | `POST` | `/v13/toolbox/mcp-service/tool/list` | MCP 服务工具清单 | McpServiceIdReqVO | `Response<List<McpToolVO>>` | `20070` |
| 47 | `POST` | `/v13/toolbox/mcp-service/credential/update` | 配置 MCP 服务凭据 | McpCredentialUpdateReqVO | `Response<Map<String, CredentialFieldVO>>` | `20070`、`20074` |
| 48 | `POST` | `/v13/toolbox/mcp-service/credential/delete` | 删除 MCP 服务凭据 | McpCredentialDeleteReqVO | `Response<Boolean>` | `20070` |
| 49 | `POST` | `/v13/models/create` | 新建模型 | ModelSaveReqVO | `Response<ModelInfoVO>` | `20071`、`20072`、`20079` |
| 50 | `POST` | `/v13/models/update` | 修改模型 | ModelSaveReqVO | `Response<ModelInfoVO>` | `20070`、`20079` |
| 51 | `POST` | `/v13/models/delete` | 删除模型 | ModelCodeReqVO | `Response<Boolean>` | `20070`、`20077` |
| 52 | `POST` | `/v13/models/credential/update` | 配置模型凭据 | ModelCredentialUpdateReqVO | `Response<Map<String, CredentialFieldVO>>` | `20070`、`20074` |
| 53 | `POST` | `/v13/models/credential/status` | 查询模型凭据状态 | ModelCodeReqVO | `Response<Map<String, CredentialFieldVO>>` | — |
| 54 | `POST` | `/v13/toolbox/skill/list` | 技能清单 | SkillListReqVO | `Response<SkillListVO>` | — |
| 55 | `POST` | `/v13/toolbox/skill/catalog/list` | 技能目录清单 | — | `Response<List<SkillCatalogItemVO>>` | — |
| 56 | `POST` | `/v13/toolbox/skill/catalog/register` | 注册技能包 | SkillRegisterReqVO | `Response<SkillRegisterResultVO>` | `20070`、`20073` |
| 57 | `POST` | `/v13/toolbox/skill/catalog/install` | 安装技能 | SkillInstallReqVO | `Response<Map<String, Object>>` | `20070` |
| 58 | `POST` | `/v13/toolbox/skill/catalog/delete` | 删除技能 | SkillCatalogIdReqVO | `Response<Boolean>` | `20070` |
| 59 | `POST` | `/v13/toolbox/skill/file/list` | 技能包文件清单 | SkillCatalogIdReqVO | `Response<List<SkillFileVO>>` | `20070` |
| 60 | `GET` | `/v13/toolbox/skill/file/content` | 技能包文件内容 | query 参数 | `Response<SkillFileContentVO>` | `20070` |
| 61 | `GET` | `/v13/toolbox/tools/catalog` | 工具目录 | — | `Response<ToolCatalogVO>` | — |
| 62 | `GET` | `/v13/toolbox/tools/selection` | 查询工具选择 | — | `Response<String>` | — |
| 63 | `POST` | `/v13/toolbox/tools/selection` | 保存工具选择 | ToolSelectionReqVO | `Response<String>` | — |

### VO 字典

**`DownloadTaskVO`**

| 字段 | 类型 |
|---|---|
| `taskId` | `String` |
| `modelName` | `String` |
| `status` | `String` |
| `progress` | `Integer` |
| `error` | `String` |

**`EngineIdReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |

**`EngineSaveReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `code` | `String` |
| `category` | `String` |
| `name` | `String` |
| `description` | `String` |
| `config` | `Map<String, Object>` |
| `indexConfig` | `Map<String, Object>` |
| `status` | `String` |
| `isDefault` | `Boolean` |

**`EngineTestReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `category` | `String` |
| `config` | `Map<String, Object>` |
| `engineType` | `String` |

**`EngineTestResultVO`**

| 字段 | 类型 |
|---|---|
| `ok` | `Boolean` |
| `message` | `String` |
| `statusCode` | `Integer` |
| `elapsedMs` | `Long` |
| `bucketCreated` | `Boolean` |

**`McpCredentialDeleteReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `field` | `String` |

**`McpCredentialUpdateReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `body` | `Map<String, String>` |

**`McpServiceIdReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |

**`McpServiceSaveReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `usageInstructions` | `String` |
| `enabled` | `Boolean` |
| `transportType` | `String` |
| `url` | `String` |
| `headers` | `Map<String, String>` |
| `authConfig` | `McpAuthConfigVO` |
| `advancedConfig` | `McpAdvancedConfigVO` |
| `stdioConfig` | `McpStdioConfigVO` |
| `envVars` | `Map<String, String>` |

**`McpServiceTestReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `parameters` | `McpServiceSaveReqVO` |

**`McpServiceVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `tenantId` | `Long` |
| `name` | `String` |
| `description` | `String` |
| `usageInstructions` | `String` |
| `enabled` | `Boolean` |
| `transportType` | `String` |
| `url` | `String` |
| `headers` | `Map<String, String>` |
| `authConfig` | `McpAuthConfigVO` |
| `advancedConfig` | `McpAdvancedConfigVO` |
| `stdioConfig` | `McpStdioConfigVO` |
| `envVars` | `Map<String, String>` |
| `isBuiltin` | `Boolean` |
| `credentials` | `Map<String, CredentialFieldVO>` |
| `createTime` | `String` |
| `updateTime` | `String` |
| `catalog` | `McpCatalogVO` |

**`McpTestResultVO`**

| 字段 | 类型 |
|---|---|
| `success` | `Boolean` |
| `message` | `String` |
| `description` | `String` |
| `oauthRequired` | `Boolean` |
| `tools` | `List<McpToolVO>` |
| `resources` | `List<McpResourceVO>` |

**`ModelCodeReqVO`**

| 字段 | 类型 |
|---|---|
| `code` | `String` |

**`ModelCredentialUpdateReqVO`**

| 字段 | 类型 |
|---|---|
| `code` | `String` |
| `body` | `Map<String, String>` |

**`ModelInfoVO`**

| 字段 | 类型 |
|---|---|
| `code` | `String` |
| `name` | `String` |
| `provider` | `String` |
| `description` | `String` |
| `webSearch` | `Boolean` |

**`ModelSaveReqVO`**

| 字段 | 类型 |
|---|---|
| `code` | `String` |
| `name` | `String` |
| `provider` | `String` |
| `apiKey` | `String` |
| `baseUrl` | `String` |
| `description` | `String` |
| `webSearch` | `Boolean` |
| `enabled` | `Boolean` |

**`OllamaDownloadReqVO`**

| 字段 | 类型 |
|---|---|
| `modelName` | `String` |

**`OllamaModelCheckReqVO`**

| 字段 | 类型 |
|---|---|
| `models` | `List<String>` |

**`OllamaStatusVO`**

| 字段 | 类型 |
|---|---|
| `available` | `Boolean` |
| `version` | `String` |
| `error` | `String` |
| `baseUrl` | `String` |

**`ParserEngineConfigVO`**

| 字段 | 类型 |
|---|---|
| `docreaderAddr` | `String` |
| `docreaderTransport` | `String` |
| `mineruEndpoint` | `String` |
| `mineruApiKey` | `String` |
| `mineruServerApiKey` | `String` |
| `mineruTier` | `String` |
| `mineruModel` | `String` |
| `mineruEffort` | `String` |
| `mineruVlmServerUrl` | `String` |
| `mineruEnableFormula` | `Boolean` |
| `mineruEnableTable` | `Boolean` |
| `mineruParseMethod` | `String` |
| `mineruEnableOcr` | `Boolean` |
| `mineruLanguage` | `String` |
| `mineruCloudModel` | `String` |
| `mineruCloudEnableFormula` | `Boolean` |
| `mineruCloudEnableTable` | `Boolean` |
| `mineruCloudEnableOcr` | `Boolean` |
| `mineruCloudLanguage` | `String` |
| `paddleocrVlEndpoint` | `String` |
| `paddleocrVlUseSealRecognition` | `Boolean` |
| `paddleocrVlUseChartRecognition` | `Boolean` |
| `paddleocrVlCloudToken` | `String` |
| `paddleocrVlCloudModel` | `String` |
| `paddleocrVlCloudUseSealRecognition` | `Boolean` |
| `paddleocrVlCloudUseChartRecognition` | `Boolean` |

**`ParserReconnectReqVO`**

| 字段 | 类型 |
|---|---|
| `addr` | `String` |

**`SandboxCheckReqVO`**

| 字段 | 类型 |
|---|---|
| `config` | `Map<String, Object>` |
| `configId` | `String` |
| `deep` | `Boolean` |
| `ensureStandard` | `Boolean` |
| `replaceStandard` | `Boolean` |
| `ensureDesktop` | `Boolean` |
| `replaceDesktop` | `Boolean` |

**`SandboxConfigRecordVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `sandboxType` | `String` |
| `config` | `Map<String, Object>` |
| `createdAt` | `String` |
| `updatedAt` | `String` |

**`SandboxConfigSaveReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `sandboxType` | `String` |
| `config` | `Map<String, Object>` |

**`SkillCatalogIdReqVO`**

| 字段 | 类型 |
|---|---|
| `catalogId` | `String` |

**`SkillFileContentVO`**

| 字段 | 类型 |
|---|---|
| `path` | `String` |
| `size` | `Long` |
| `encoding` | `String` |
| `content` | `String` |
| `mediaType` | `String` |
| `truncated` | `Boolean` |
| `binary` | `Boolean` |

**`SkillInstallReqVO`**

| 字段 | 类型 |
|---|---|
| `catalogId` | `String` |
| `sandboxConfigIds` | `List<String>` |
| `sandboxConfigNames` | `Map<String, String>` |

**`SkillListReqVO`**

| 字段 | 类型 |
|---|---|
| `sandboxConfigId` | `String` |

**`SkillListVO`**

| 字段 | 类型 |
|---|---|
| `skills` | `List<SkillInfoVO>` |
| `skillsAvailable` | `Boolean` |

**`SkillRegisterReqVO`**

| 字段 | 类型 |
|---|---|
| `source` | `String` |

**`SkillRegisterResultVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `version` | `String` |
| `description` | `String` |

**`StorageBackendSaveReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `provider` | `String` |
| `description` | `String` |
| `config` | `StorageBackendConfigVO` |
| `status` | `String` |
| `isDefault` | `Boolean` |

**`StorageBackendVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `tenantId` | `Long` |
| `name` | `String` |
| `provider` | `String` |
| `config` | `StorageBackendConfigVO` |
| `source` | `String` |
| `status` | `String` |
| `legacyAlias` | `Boolean` |
| `createdAt` | `String` |
| `updatedAt` | `String` |

**`ToolCatalogVO`**

| 字段 | 类型 |
|---|---|
| `tools` | `List<AvailableToolVO>` |
| `defaultTools` | `List<String>` |
| `switchManagedTools` | `List<String>` |

**`ToolSelectionReqVO`**

| 字段 | 类型 |
|---|---|
| `tools` | `String` |

**`VectorStoreEntityVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `engineType` | `String` |
| `connectionConfig` | `Map<String, Object>` |
| `indexConfig` | `Map<String, Object>` |
| `source` | `String` |
| `readonly` | `Boolean` |
| `tenantId` | `Long` |
| `createdAt` | `String` |
| `updatedAt` | `String` |

**`WebSearchProviderPatchReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `isDefault` | `Boolean` |

**`WebSearchProviderSaveReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `provider` | `String` |
| `description` | `String` |
| `parameters` | `Map<String, Object>` |
| `isDefault` | `Boolean` |

**`WebSearchProviderVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `tenantId` | `Long` |
| `name` | `String` |
| `provider` | `String` |
| `description` | `String` |
| `parameters` | `Map<String, Object>` |
| `isDefault` | `Boolean` |
| `credentials` | `Map<String, CredentialFieldVO>` |
| `createdAt` | `String` |
| `updatedAt` | `String` |

---

## 产物库

- **实现者**：impl-artifacts · **模块**：smartqa-chat
- **前缀**：`/v13/artifact/**`
- **端点数**：5

### 接口表

| # | 方法 | 路径 | 说明 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|---|
| 1 | `POST` | `/v13/artifact/list` | 产物列表 | ArtifactListReqVO | `PageResponse<ArtifactVO>` | — |
| 2 | `POST` | `/v13/artifact/delete` | 删除产物 | ArtifactDeleteReqVO | `Response<ArtifactDeleteResultVO>` | `20040`、`20043`、`20044` |
| 3 | `GET` | `/v13/artifact/download` | 下载产物 | query 参数 | `ResponseEntity<byte[]>` | `20040`、`20041`、`20042` |
| 4 | `GET` | `/v13/artifact/content` | 产物内容预览 | query 参数 | `Response<ArtifactContentVO>` | `20040`、`20046`、`20047` |
| 5 | `GET` | `/v13/artifact/categories` | 产物分类扩展名 | — | `Response<List<String>>` | — |

### VO 字典

**`ArtifactContentVO`**

| 字段 | 类型 |
|---|---|
| `fileName` | `String` |
| `fileType` | `String` |
| `content` | `String` |

**`ArtifactDeleteReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `sessionId` | `String` |
| `messageId` | `String` |
| `index` | `Integer` |

**`ArtifactDeleteResultVO`**

| 字段 | 类型 |
|---|---|
| `fileName` | `String` |
| `deleted` | `Integer` |

**`ArtifactListReqVO`**

| 字段 | 类型 |
|---|---|
| `keyword` | `String` |
| `fileTypes` | `List<String>` |

**`ArtifactVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `sessionId` | `String` |
| `sessionTitle` | `String` |
| `messageId` | `String` |
| `index` | `Integer` |
| `handle` | `String` |
| `fileName` | `String` |
| `fileType` | `String` |
| `fileSize` | `Long` |
| `sourcePath` | `String` |
| `createTime` | `Instant` |
| `versionCount` | `Integer` |

---

## 自动化与通知

- **实现者**：impl-automation · **模块**：smartqa-chat
- **前缀**：`/v13/automation/**` · `/v13/notification/**`
- **端点数**：16

### 接口表

| # | 方法 | 路径 | 说明 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|---|
| 1 | `POST` | `/v13/automation/list` | 自动化任务列表 | AutomationListReqVO | `PageResponse<AutomationVO>` | — |
| 2 | `POST` | `/v13/automation/detail` | 自动化任务详情 | AutomationIdReqVO | `Response<AutomationVO>` | `20050` |
| 3 | `POST` | `/v13/automation/create` | 新建自动化任务 | AutomationCreateReqVO | `Response<AutomationVO>` | `20051`、`20052`、`20053`、`20054` |
| 4 | `POST` | `/v13/automation/update` | 编辑自动化任务 | AutomationUpdateReqVO | `Response<AutomationVO>` | `20050`、`20052`、`20054` |
| 5 | `POST` | `/v13/automation/delete` | 删除自动化任务 | AutomationIdReqVO | `Response<Boolean>` | `20050`、`20057` |
| 6 | `POST` | `/v13/automation/pause` | 暂停自动化任务 | AutomationIdReqVO | `Response<AutomationVO>` | `20050` |
| 7 | `POST` | `/v13/automation/resume` | 恢复自动化任务 | AutomationIdReqVO | `Response<AutomationVO>` | `20050` |
| 8 | `POST` | `/v13/automation/run` | 立即运行自动化任务 | AutomationIdReqVO | `Response<AutomationRunVO>` | `20050`、`20056` |
| 9 | `POST` | `/v13/automation/validate-trigger` | 校验触发条件 | AutomationValidateTriggerReqVO | `Response<ValidateTriggerResultVO>` | `20054` |
| 10 | `POST` | `/v13/automation/runs/list` | 自动化运行历史 | AutomationRunsListReqVO | `PageResponse<AutomationRunVO>` | `20050` |
| 11 | `POST` | `/v13/automation/run/cancel` | 取消一次运行 | AutomationRunCancelReqVO | `Response<AutomationRunVO>` | `20055` |
| 12 | `POST` | `/v13/automation/grant/list` | 自动化授权列表 | AutomationIdReqVO | `Response<List<AutomationGrantVO>>` | `20050` |
| 13 | `POST` | `/v13/automation/grant/create` | 新增自动化授权 | AutomationGrantCreateReqVO | `Response<AutomationGrantVO>` | `20050` |
| 14 | `POST` | `/v13/automation/grant/delete` | 撤销自动化授权 | AutomationGrantDeleteReqVO | `Response<Boolean>` | `20059` |
| 15 | `GET` | `/v13/notification/list` | 站内通知列表 | query 参数 | `Response<NotificationListVO>` | — |
| 16 | `POST` | `/v13/notification/read` | 通知全部已读 | — | `Response<Integer>` | — |

### VO 字典

**`AutomationCreateReqVO`**

| 字段 | 类型 |
|---|---|
| `name` | `String` |
| `description` | `String` |
| `modelId` | `String` |
| `instruction` | `String` |
| `trigger` | `AutomationTriggerVO` |
| `sessionMode` | `String` |
| `carryLastResult` | `Boolean` |
| `misfirePolicy` | `String` |
| `overlapPolicy` | `String` |
| `accessLevel` | `String` |
| `approvalTimeoutMinutes` | `Integer` |
| `limits` | `AutomationLimitsVO` |
| `notifyOnSuccess` | `Boolean` |

**`AutomationGrantCreateReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `promptId` | `String` |

**`AutomationGrantDeleteReqVO`**

| 字段 | 类型 |
|---|---|
| `grantId` | `String` |

**`AutomationGrantVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `grantKey` | `String` |
| `label` | `String` |
| `risk` | `String` |
| `promptId` | `String` |
| `createTime` | `String` |
| `lastUsedAt` | `String` |
| `lapse` | `String` |

**`AutomationIdReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |

**`AutomationListReqVO`**

| 字段 | 类型 |
|---|---|
| `enabled` | `Boolean` |
| `keyword` | `String` |

**`AutomationRunCancelReqVO`**

| 字段 | 类型 |
|---|---|
| `runId` | `String` |

**`AutomationRunVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `automationId` | `String` |
| `scheduledAt` | `String` |
| `triggerKind` | `String` |
| `status` | `String` |
| `sessionId` | `String` |
| `userMessageId` | `String` |
| `assistantMessageId` | `String` |
| `pendingPromptId` | `String` |
| `cancelRequested` | `Boolean` |
| `answer` | `String` |
| `error` | `String` |
| `startedAt` | `String` |
| `finishedAt` | `String` |
| `createTime` | `String` |

**`AutomationRunsListReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |

**`AutomationUpdateReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `modelId` | `String` |
| `instruction` | `String` |
| `trigger` | `AutomationTriggerVO` |
| `sessionMode` | `String` |
| `carryLastResult` | `Boolean` |
| `misfirePolicy` | `String` |
| `overlapPolicy` | `String` |
| `accessLevel` | `String` |
| `approvalTimeoutMinutes` | `Integer` |
| `limits` | `AutomationLimitsVO` |
| `notifyOnSuccess` | `Boolean` |

**`AutomationVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `enabled` | `Boolean` |
| `modelId` | `String` |
| `instruction` | `String` |
| `trigger` | `AutomationTriggerVO` |
| `sessionMode` | `String` |
| `persistentSessionId` | `String` |
| `carryLastResult` | `Boolean` |
| `misfirePolicy` | `String` |
| `overlapPolicy` | `String` |
| `accessLevel` | `String` |
| `approvalTimeoutMinutes` | `Integer` |
| `limits` | `AutomationLimitsVO` |
| `notifyOnSuccess` | `Boolean` |
| `nextRunAt` | `String` |
| `lastRunAt` | `String` |
| `lastSuccessAt` | `String` |
| `lastRunStatus` | `String` |
| `activeRunStatus` | `String` |
| `consecutiveFailures` | `Integer` |
| `pausedReason` | `String` |
| `createTime` | `String` |
| `updateTime` | `String` |

**`AutomationValidateTriggerReqVO`**

| 字段 | 类型 |
|---|---|
| `trigger` | `AutomationTriggerVO` |

**`NotificationListVO`**

| 字段 | 类型 |
|---|---|
| `items` | `List<NotificationVO>` |
| `pending` | `long` |
| `unread` | `long` |
| `readCount` | `long` |
| `nextCursor` | `String` |

**`ValidateTriggerResultVO`**

| 字段 | 类型 |
|---|---|
| `nextRuns` | `List<String>` |

---

## 组织成员与设置

- **实现者**：impl-org · **模块**：smartqa-memory
- **前缀**：`/v13/org/**` · `/v13/member/**` · `/v13/tenant/**` · `/v13/audit/**` · `/v13/apikey/**` · `/v13/settings/**`
- **端点数**：41

### 接口表

| # | 方法 | 路径 | 说明 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|---|
| 1 | `POST` | `/v13/apikey/list` | API 密钥列表 | ApiKeyListReqVO | `Response<List<ApiKeyVO>>` | — |
| 2 | `POST` | `/v13/apikey/create` | 签发 API 密钥 | ApiKeyCreateReqVO | `Response<ApiKeyCreatedVO>` | `20069` |
| 3 | `POST` | `/v13/apikey/update` | 更新 API 密钥 | ApiKeyUpdateReqVO | `Response<ApiKeyVO>` | `20060` |
| 4 | `POST` | `/v13/apikey/delete` | 吊销 API 密钥 | ApiKeyIdReqVO | `Response<Boolean>` | `20060` |
| 5 | `POST` | `/v13/audit/list` | 审计日志列表 | AuditListReqVO | `CursorResponse<AuditLogVO>` | — |
| 6 | `POST` | `/v13/member/list` | 空间成员列表 | MemberListReqVO | `PageResponse<TenantMemberVO>` | — |
| 7 | `POST` | `/v13/member/invite` | 邀请空间成员 | MemberInviteReqVO | `Response<TenantMemberVO>` | `20068` |
| 8 | `POST` | `/v13/member/update-role` | 改空间成员角色 | MemberRoleReqVO | `Response<Boolean>` | `20065`、`20067` |
| 9 | `POST` | `/v13/member/delete` | 移除空间成员 | MemberIdReqVO | `Response<Boolean>` | `20065`、`20067` |
| 10 | `POST` | `/v13/member/leave` | 退出空间 | MemberIdReqVO | `Response<Boolean>` | `20065`、`20067` |
| 11 | `POST` | `/v13/org/list` | 组织列表 | OrgListReqVO | `OrganizationPageResponse` | — |
| 12 | `POST` | `/v13/org/detail` | 组织详情 | OrgDetailReqVO | `Response<OrganizationVO>` | `20060` |
| 13 | `POST` | `/v13/org/create` | 新建组织 | OrgCreateReqVO | `Response<OrganizationVO>` | `20061`、`20062` |
| 14 | `POST` | `/v13/org/update` | 更新组织 | OrgUpdateReqVO | `Response<OrganizationVO>` | `20060`、`20062` |
| 15 | `POST` | `/v13/org/delete` | 删除组织 | OrgIdReqVO | `Response<Boolean>` | `20060`、`20063` |
| 16 | `POST` | `/v13/org/invite-code` | 生成邀请码 | OrgIdReqVO | `Response<InviteCodeVO>` | `20060` |
| 17 | `GET` | `/v13/org/preview` | 预览邀请码对应的组织 | query 参数 | `Response<OrganizationPreviewVO>` | `20064` |
| 18 | `POST` | `/v13/org/search` | 搜索组织 | OrgSearchReqVO | `PageResponse<SearchableOrganizationVO>` | — |
| 19 | `POST` | `/v13/org/member/list` | 组织成员列表 | OrgMemberListReqVO | `PageResponse<OrganizationMemberVO>` | `20060` |
| 20 | `POST` | `/v13/org/member/invite` | 邀请组织成员 | OrgMemberInviteReqVO | `Response<Boolean>` | `20060`、`20068` |
| 21 | `POST` | `/v13/org/member/update-role` | 改组织成员角色 | OrgMemberRoleReqVO | `Response<Boolean>` | `20065`、`20067`、`20068` |
| 22 | `POST` | `/v13/org/member/delete` | 移除组织成员 | OrgMemberDeleteReqVO | `Response<Boolean>` | `20065`、`20067` |
| 23 | `POST` | `/v13/org/join` | 用邀请码加入组织 | OrgJoinReqVO | `Response<OrganizationVO>` | `20064`、`20066` |
| 24 | `POST` | `/v13/org/join-by-id` | 按 ID 申请加入组织 | OrgJoinByIdReqVO | `Response<OrganizationVO>` | `20060`、`20066` |
| 25 | `POST` | `/v13/org/leave` | 退出组织 | OrgIdReqVO | `Response<Boolean>` | `20060`、`20067` |
| 26 | `POST` | `/v13/org/join-request/list` | 加入申请列表 | OrgJoinRequestListReqVO | `PageResponse<JoinRequestVO>` | `20060` |
| 27 | `POST` | `/v13/org/join-request/review` | 审批加入申请 | OrgJoinRequestReviewReqVO | `Response<Boolean>` | `20060`、`20068` |
| 28 | `POST` | `/v13/org/request-upgrade` | 申请升级角色 | OrgRequestUpgradeReqVO | `Response<Boolean>` | `20060`、`20068` |
| 29 | `POST` | `/v13/org/agent-share/list` | 组织共享的智能体列表 | AgentShareListReqVO | `PageResponse<AgentShareVO>` | `20060` |
| 30 | `POST` | `/v13/org/agent-share/create` | 共享智能体到组织 | AgentShareCreateReqVO | `Response<AgentShareVO>` | `20037`、`20038`、`20060` |
| 31 | `POST` | `/v13/org/agent-share/delete` | 取消智能体共享 | AgentShareDeleteReqVO | `Response<Boolean>` | `20037` |
| 32 | `POST` | `/v13/org/tenant-search` | 搜索可邀请的空间 | OrgTenantSearchReqVO | `Response<List<TenantInviteCandidateVO>>` | — |
| 33 | `GET` | `/v13/settings` | 系统设置 | query 参数 | `Response<Map<String, Object>>` | — |
| 34 | `POST` | `/v13/settings/update` | 保存系统设置 | SettingsUpdateReqVO | `Response<Boolean>` | — |
| 35 | `GET` | `/v13/settings/assistant` | 助手偏好 | query 参数 | `Response<AssistantSettingsVO>` | — |
| 36 | `POST` | `/v13/settings/assistant/update` | 保存助手偏好 | AssistantSettingsReqVO | `Response<AssistantSettingsVO>` | — |
| 37 | `GET` | `/v13/settings/memory` | 记忆设置 | query 参数 | `Response<MemorySettingsVO>` | — |
| 38 | `POST` | `/v13/settings/memory/update` | 保存记忆配置 | MemorySettingsUpdateReqVO | `Response<MemorySettingsVO>` | — |
| 39 | `POST` | `/v13/settings/memory/enabled` | 记忆开关 | MemoryEnabledReqVO | `Response<MemorySettingsVO>` | — |
| 40 | `GET` | `/v13/tenant/info` | 空间信息 | query 参数 | `Response<TenantInfoVO>` | `20060` |
| 41 | `POST` | `/v13/tenant/update` | 更新空间信息 | TenantUpdateReqVO | `Response<TenantInfoVO>` | `20060` |

### VO 字典

**`AgentShareCreateReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `organizationId` | `String` |
| `permission` | `String` |
| `agentName` | `String` |
| `agentAvatar` | `String` |
| `scopeKb` | `List<String>` |
| `scopeWebSearch` | `Boolean` |
| `scopeMcp` | `List<String>` |
| `operatorUserId` | `String` |

**`AgentShareDeleteReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `shareId` | `String` |
| `operatorUserId` | `String` |

**`AgentShareListReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `operatorUserId` | `String` |

**`AgentShareVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `agentId` | `String` |
| `agentName` | `String` |
| `organizationId` | `String` |
| `organizationName` | `String` |
| `sharedByUserId` | `String` |
| `sharedByUsername` | `String` |
| `sourceTenantId` | `Long` |
| `permission` | `String` |
| `myRoleInOrg` | `String` |
| `myPermission` | `String` |
| `createTime` | `LocalDateTime` |
| `scopeKb` | `List<String>` |
| `scopeKbCount` | `Integer` |
| `scopeWebSearch` | `Boolean` |
| `scopeMcp` | `List<String>` |
| `scopeMcpCount` | `Integer` |
| `agentAvatar` | `String` |

**`ApiKeyCreateReqVO`**

| 字段 | 类型 |
|---|---|
| `name` | `String` |
| `fullAccess` | `Boolean` |
| `knowledgeBaseIds` | `List<String>` |
| `capabilities` | `List<String>` |
| `expiresAtUnix` | `Long` |
| `scopeType` | `String` |
| `operatorUserId` | `String` |

**`ApiKeyCreatedVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `scopeType` | `String` |
| `name` | `String` |
| `apiKey` | `String` |
| `token` | `String` |
| `fullAccess` | `Boolean` |
| `knowledgeBaseIds` | `List<String>` |
| `capabilities` | `List<String>` |
| `expiresAt` | `LocalDateTime` |
| `createTime` | `LocalDateTime` |

**`ApiKeyIdReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `operatorUserId` | `String` |

**`ApiKeyListReqVO`**

| 字段 | 类型 |
|---|---|
| `scopeType` | `String` |
| `operatorUserId` | `String` |

**`ApiKeyUpdateReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `name` | `String` |
| `fullAccess` | `Boolean` |
| `knowledgeBaseIds` | `List<String>` |
| `capabilities` | `List<String>` |
| `expiresAtUnix` | `Long` |
| `operatorUserId` | `String` |

**`ApiKeyVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `scopeType` | `String` |
| `name` | `String` |
| `apiKey` | `String` |
| `fullAccess` | `Boolean` |
| `knowledgeBaseIds` | `List<String>` |
| `capabilities` | `List<String>` |
| `lastUsedAt` | `LocalDateTime` |
| `expiresAt` | `LocalDateTime` |
| `createTime` | `LocalDateTime` |

**`AssistantSettingsReqVO`**

| 字段 | 类型 |
|---|---|
| `displayName` | `String` |
| `maxAccessLevel` | `String` |
| `operatorUserId` | `String` |

**`AssistantSettingsVO`**

| 字段 | 类型 |
|---|---|
| `displayName` | `String` |
| `maxAccessLevel` | `String` |

**`AuditListReqVO`**

| 字段 | 类型 |
|---|---|
| `afterId` | `Long` |
| `limit` | `Integer` |
| `action` | `String` |
| `outcome` | `String` |
| `actor` | `String` |
| `tenantId` | `Long` |
| `operatorUserId` | `String` |

**`AuditLogVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `tenantId` | `Long` |
| `actorUserId` | `String` |
| `actorRole` | `String` |
| `action` | `String` |
| `scopeType` | `String` |
| `scopeId` | `String` |
| `targetType` | `String` |
| `targetId` | `String` |
| `targetUserId` | `String` |
| `requestPath` | `String` |
| `requestMethod` | `String` |
| `outcome` | `String` |
| `details` | `Map<String, Object>` |
| `createTime` | `LocalDateTime` |

**`InviteCodeVO`**

| 字段 | 类型 |
|---|---|
| `inviteCode` | `String` |

**`JoinRequestVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `userId` | `String` |
| `username` | `String` |
| `email` | `String` |
| `message` | `String` |
| `requestType` | `String` |
| `prevRole` | `String` |
| `requestedRole` | `String` |
| `status` | `String` |
| `createTime` | `LocalDateTime` |
| `reviewedAt` | `LocalDateTime` |

**`MemberIdReqVO`**

| 字段 | 类型 |
|---|---|
| `userId` | `String` |
| `tenantId` | `Long` |
| `operatorUserId` | `String` |

**`MemberInviteReqVO`**

| 字段 | 类型 |
|---|---|
| `email` | `String` |
| `role` | `String` |
| `tenantId` | `Long` |
| `operatorUserId` | `String` |

**`MemberListReqVO`**

| 字段 | 类型 |
|---|---|
| `q` | `String` |
| `tenantId` | `Long` |
| `operatorUserId` | `String` |

**`MemberRoleReqVO`**

| 字段 | 类型 |
|---|---|
| `userId` | `String` |
| `role` | `String` |
| `tenantId` | `Long` |
| `operatorUserId` | `String` |

**`MemoryEnabledReqVO`**

| 字段 | 类型 |
|---|---|
| `enabled` | `Boolean` |
| `operatorUserId` | `String` |

**`MemorySettingsUpdateReqVO`**

| 字段 | 类型 |
|---|---|
| `enabled` | `Boolean` |
| `writeMode` | `String` |
| `extractModelId` | `String` |
| `maxItems` | `Integer` |
| `extractDelaySeconds` | `Integer` |
| `extractMinIntervalSeconds` | `Integer` |
| `extractInstructions` | `String` |
| `interestThreshold` | `Double` |
| `retrievalConditioning` | `Boolean` |
| `embeddingModelId` | `String` |
| `vectorRecall` | `Boolean` |
| `operatorUserId` | `String` |

**`MemorySettingsVO`**

| 字段 | 类型 |
|---|---|
| `workspaceEnabled` | `Boolean` |
| `userEnabled` | `Boolean` |
| `effective` | `Boolean` |
| `writeMode` | `String` |
| `itemCount` | `Integer` |
| `maxItems` | `Integer` |

**`OrgCreateReqVO`**

| 字段 | 类型 |
|---|---|
| `name` | `String` |
| `description` | `String` |
| `avatar` | `String` |
| `inviteCodeValidityDays` | `Integer` |
| `memberLimit` | `Integer` |
| `requireApproval` | `Boolean` |
| `searchable` | `Boolean` |
| `operatorUserId` | `String` |

**`OrgDetailReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `operatorUserId` | `String` |

**`OrgIdReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `operatorUserId` | `String` |

**`OrgJoinByIdReqVO`**

| 字段 | 类型 |
|---|---|
| `organizationId` | `String` |
| `message` | `String` |
| `role` | `String` |
| `operatorUserId` | `String` |

**`OrgJoinReqVO`**

| 字段 | 类型 |
|---|---|
| `inviteCode` | `String` |
| `operatorUserId` | `String` |

**`OrgJoinRequestListReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `status` | `String` |
| `operatorUserId` | `String` |

**`OrgJoinRequestReviewReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `requestId` | `String` |
| `approved` | `Boolean` |
| `message` | `String` |
| `role` | `String` |
| `operatorUserId` | `String` |

**`OrgListReqVO`**

| 字段 | 类型 |
|---|---|
| `scope` | `String` |
| `keyword` | `String` |
| `operatorUserId` | `String` |

**`OrgMemberDeleteReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `tenantId` | `Long` |
| `userId` | `String` |
| `operatorUserId` | `String` |

**`OrgMemberInviteReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `tenantId` | `Long` |
| `userId` | `String` |
| `role` | `String` |
| `operatorUserId` | `String` |

**`OrgMemberListReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `operatorUserId` | `String` |

**`OrgMemberRoleReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `tenantId` | `Long` |
| `userId` | `String` |
| `role` | `String` |
| `operatorUserId` | `String` |

**`OrgRequestUpgradeReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `requestedRole` | `String` |
| `message` | `String` |
| `operatorUserId` | `String` |

**`OrgSearchReqVO`**

| 字段 | 类型 |
|---|---|
| `q` | `String` |
| `limit` | `Integer` |
| `operatorUserId` | `String` |

**`OrgTenantSearchReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `q` | `String` |
| `limit` | `Integer` |
| `operatorUserId` | `String` |

**`OrgUpdateReqVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `avatar` | `String` |
| `inviteCodeValidityDays` | `Integer` |
| `memberLimit` | `Integer` |
| `requireApproval` | `Boolean` |
| `searchable` | `Boolean` |
| `operatorUserId` | `String` |

**`OrganizationMemberVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `userId` | `String` |
| `representativeUserId` | `String` |
| `username` | `String` |
| `email` | `String` |
| `avatar` | `String` |
| `role` | `String` |
| `tenantId` | `Long` |
| `tenantName` | `String` |
| `joinedAt` | `LocalDateTime` |

**`OrganizationPreviewVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `avatar` | `String` |
| `memberCount` | `Integer` |
| `shareCount` | `Integer` |
| `agentShareCount` | `Integer` |
| `isAlreadyMember` | `Boolean` |
| `requireApproval` | `Boolean` |
| `createTime` | `LocalDateTime` |

**`OrganizationVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `avatar` | `String` |
| `ownerId` | `String` |
| `ownerTenantId` | `Long` |
| `inviteCode` | `String` |
| `inviteCodeExpiresAt` | `LocalDateTime` |
| `inviteCodeValidityDays` | `Integer` |
| `requireApproval` | `Boolean` |
| `searchable` | `Boolean` |
| `memberLimit` | `Integer` |
| `memberCount` | `Integer` |
| `shareCount` | `Integer` |
| `agentShareCount` | `Integer` |
| `pendingJoinRequestCount` | `Integer` |
| `isOwner` | `Boolean` |
| `myRole` | `String` |
| `hasPendingUpgrade` | `Boolean` |
| `createTime` | `LocalDateTime` |
| `updateTime` | `LocalDateTime` |

**`SearchableOrganizationVO`**

| 字段 | 类型 |
|---|---|
| `id` | `String` |
| `name` | `String` |
| `description` | `String` |
| `avatar` | `String` |
| `memberCount` | `Integer` |
| `memberLimit` | `Integer` |
| `shareCount` | `Integer` |
| `agentShareCount` | `Integer` |
| `isAlreadyMember` | `Boolean` |
| `requireApproval` | `Boolean` |

**`SettingsUpdateReqVO`**

| 字段 | 类型 |
|---|---|
| `settings` | `Map<String, Object>` |
| `scopeType` | `String` |
| `scopeId` | `String` |
| `operatorUserId` | `String` |

**`TenantInfoVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `name` | `String` |
| `description` | `String` |
| `status` | `String` |
| `business` | `String` |
| `storageQuota` | `Long` |
| `storageUsed` | `Long` |
| `createTime` | `LocalDateTime` |
| `updateTime` | `LocalDateTime` |

**`TenantMemberVO`**

| 字段 | 类型 |
|---|---|
| `userId` | `String` |
| `email` | `String` |
| `username` | `String` |
| `avatar` | `String` |
| `role` | `String` |
| `status` | `String` |
| `invitedBy` | `String` |
| `joinedAt` | `LocalDateTime` |

**`TenantUpdateReqVO`**

| 字段 | 类型 |
|---|---|
| `tenantId` | `Long` |
| `name` | `String` |
| `description` | `String` |
| `operatorUserId` | `String` |

---

## 知识库文件夹树

- **实现者**：impl-kbfolder · **模块**：smartqa-knowledge
- **前缀**：`/customer-service/folder/**`
- **端点数**：5

### 接口表

| # | 方法 | 路径 | 说明 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|---|
| 1 | `GET` | `/customer-service/folder/tree` | 知识库文件夹树 | query 参数 | `Response<FolderTreeVO>` | `20022` |
| 2 | `POST` | `/customer-service/folder/move` | 移动文件到文件夹 | FolderMoveReqVO | `Response<FolderMoveResultVO>` | `20022`、`20085`、`20086` |
| 3 | `POST` | `/customer-service/folder/rename` | 重命名文件夹 | FolderRenameReqVO | `Response<FolderRenameResultVO>` | `20022`、`20080`、`20081`、`20082`、`20085` |
| 4 | `POST` | `/customer-service/folder/file/list` | 文件夹里的文件列表 | FolderFileListReqVO | `PageResponse<FileItemVO>` | `20022` |
| 5 | `POST` | `/customer-service/folder/delete` | 删除文件夹 | FolderDeleteReqVO | `Response<FolderDeleteResultVO>` | `20080`、`20084` |

### VO 字典

**`FileItemVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `originalFileName` | `String` |
| `fileSize` | `Long` |
| `status` | `Integer` |
| `statusDesc` | `String` |
| `chunkCount` | `Integer` |
| `vectorCount` | `Integer` |
| `remark` | `String` |
| `errorMsg` | `String` |
| `folderPath` | `String` |
| `createTime` | `Instant` |
| `updateTime` | `Instant` |

**`FolderDeleteReqVO`**

| 字段 | 类型 |
|---|---|
| `kbId` | `Long` |
| `path` | `String` |

**`FolderDeleteResultVO`**

| 字段 | 类型 |
|---|---|
| `movedToRoot` | `long` |

**`FolderFileListReqVO`**

| 字段 | 类型 |
|---|---|
| `kbId` | `Long` |
| `path` | `String` |

**`FolderMoveReqVO`**

| 字段 | 类型 |
|---|---|
| `kbId` | `Long` |
| `ids` | `List<Long>` |
| `targetPath` | `String` |

**`FolderMoveResultVO`**

| 字段 | 类型 |
|---|---|
| `moved` | `long` |

**`FolderRenameReqVO`**

| 字段 | 类型 |
|---|---|
| `kbId` | `Long` |
| `path` | `String` |
| `newName` | `String` |
| `newPath` | `String` |

**`FolderRenameResultVO`**

| 字段 | 类型 |
|---|---|
| `path` | `String` |

**`FolderTreeVO`**

| 字段 | 类型 |
|---|---|
| `rootDocumentCount` | `long` |
| `totalDocumentCount` | `long` |
| `folders` | `List<FolderNodeVO>` |

---

## 任务队列

- **实现者**：impl-kbfolder · **模块**：smartqa-knowledge
- **前缀**：`/customer-service/runtime/**`
- **端点数**：4

### 接口表

| # | 方法 | 路径 | 说明 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|---|
| 1 | `GET` | `/customer-service/runtime/queue/list` | 任务队列总览 | — | `Response<RuntimeQueuesVO>` | `20087` |
| 2 | `POST` | `/customer-service/runtime/task/list` | 列队列里的任务 | RuntimeTaskListReqVO | `Response<RuntimeTaskListVO>` | `20087`、`20088` |
| 3 | `POST` | `/customer-service/runtime/task/action` | 任务动作 | RuntimeTaskActionReqVO | `Response<Boolean>` | `20088`、`20089` |
| 4 | `POST` | `/customer-service/runtime/task/purge-archived` | 清理归档队列 | RuntimePurgeReqVO | `Response<RuntimePurgeResultVO>` | `20087`、`20089` |

### VO 字典

**`RuntimePurgeReqVO`**

| 字段 | 类型 |
|---|---|
| `queue` | `String` |

**`RuntimePurgeResultVO`**

| 字段 | 类型 |
|---|---|
| `success` | `boolean` |
| `deleted` | `long` |

**`RuntimeQueuesVO`**

| 字段 | 类型 |
|---|---|
| `available` | `boolean` |
| `upstreamConcurrency` | `int` |
| `parseConcurrency` | `int` |
| `wikiConcurrency` | `int` |
| `pools` | `List<RuntimeWorkerPoolVO>` |
| `queues` | `List<QueueStatVO>` |
| `modelLimiterAvailable` | `boolean` |
| `models` | `List<ModelRuntimeStatVO>` |
| `timestamp` | `long` |

**`RuntimeTaskActionReqVO`**

| 字段 | 类型 |
|---|---|
| `queue` | `String` |
| `taskId` | `String` |
| `action` | `String` |

**`RuntimeTaskListReqVO`**

| 字段 | 类型 |
|---|---|
| `queue` | `String` |
| `state` | `String` |
| `cursor` | `String` |
| `pageSize` | `Integer` |

**`RuntimeTaskListVO`**

| 字段 | 类型 |
|---|---|
| `available` | `boolean` |
| `tasks` | `List<RuntimeTaskVO>` |
| `pageSize` | `int` |
| `hasMore` | `boolean` |
| `nextCursor` | `String` |

---

## 文档与PDF预览

- **实现者**：impl-artifacts · **模块**：smartqa-knowledge
- **前缀**：`/customer-service/file/{id}/**`
- **端点数**：2

### 接口表

| # | 方法 | 路径 | 说明 | 请求 | 响应 | 错误码 |
|---|---|---|---|---|---|---|
| 1 | `GET` | `/customer-service/file/{id}/pdf` | PDF 预览字节流 | — | `ResponseEntity<byte[]>` | `20048`、`20049` |
| 2 | `GET` | `/customer-service/file/{id}/preview` | 文件预览信息 | — | `Response<FileContentVO>` | `20046`、`20048` |

### VO 字典

**`FileContentVO`**

| 字段 | 类型 |
|---|---|
| `id` | `Long` |
| `originalFileName` | `String` |
| `fileType` | `String` |
| `content` | `String` |

---
