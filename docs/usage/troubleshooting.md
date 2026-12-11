# 常见问题

| 现象 | 多半是 | 怎么办 |
|---|---|---|
| 登录返回 **503**（不是 401） | `smartqa-auth` 没起 | 网关 `lb://smartqa-auth` 找不到实例；`deploy/logs/auth.log` 看它起没起 |
| 启动报「没有可用的 embedding API key」 | `DASHSCOPE_EMBEDDING_API_KEY` 没配 | 缺了是启动失败，不是等到上传文件才报 |
| 启动报 JWT 密钥相关的失败 | 密钥没配或短于 32 字符 | 本机：写进 `smartqa-common/src/main/resources/application-auth-local.yml`（全项目只这一份）；容器：设 `SMARTQA_AUTH_JWT_SECRET`。鉴权一律强制，没有降级开关 |
| 接口 500 + 日志说表不存在 | **DDL 没执行** | 见 `deploy/db/README.md` |
| 知识库传了文件但检索不到 | worker 读不到文件 | api 与 worker 没共享数据卷；或 ES 没装 IK 插件 |
| 建索引报 `analyzer [ik_max_word] not found` | ES 没装 IK 插件 | 跑 `es-plugin-init` 那个一次性容器 |
| 报 `Main Dict not found` | 插件只装了 jar，词典没拷进去 | 见 `compose.middleware.yml` 里 `es-plugin-init` 的注释 |
| 向量化一直不完成 | MQ 没通，或 worker 没起（8087） | `mqadmin topicList` 看 topic 有没有；worker 不发布端口，从宿主机 curl 不到是正常的 |
| 文档里说的端口和实际对不上 | 以启动参数为准 | 各模块 `application.yml` 的默认值现在与 `deploy/start-all.sh` 一致；端口表见 `docs/architecture/services.md` |
| 改了代码但接口文档没变 | 文档是生成的 | 重跑 `tools/docgen/_scan_ctrl.py` + `_gen_api_doc.py` |
| 9 个服务一个都没起来，但脚本报 launched | PowerShell 吃了 `start` 的标题引号 | `tools/qa/services.ps1` 已改成写 dispatcher `.cmd`；判断是否真起来只看 healthy 计数 |
| 一次 Ctrl+C 把服务全带走 | 它们共用同一个控制台 | `start` **不带 `/b`** 才是新控制台；日志末行是裸 `^C` 就是这个原因 |
| SSE 收到内容但一个字没吐完就断了 | 网关读超时 300s | 一次回答的硬上限是 300 秒（网关 read-timeout 与 `app.sse.timeout-ms` 都是 300s） |
| 联网搜索返回 400「模型不支持联网搜索」 | 该模型没配服务端搜索，且降级通道没开 | 换个支持的模型，或打开 `SEARXNG_ENABLED` |

## 定位顺序

1. **服务在不在** → `docker compose ps`（容器）或 `deploy/logs/*.log`（本机）
2. **健康吗** → `/actuator/health` 返回 200
3. **注册上了吗** → Nacos 控制台看服务列表（namespace `smartqa`、group `SMARTQA_GROUP`）
4. **数据在不在** → 按业务库查表（DDL 手工执行的，别忘了验表）
5. **链路断在哪** → Zipkin 按 `X-Request-Id` 串一次请求

## 相关

- 服务与端口：[`../architecture/services.md`](../architecture/services.md)
- 业务流程与排查：[`../business/`](../business/README.md)
- 部署：[`../../deploy/README.md`](../../deploy/README.md)
