# 跑起来

## 1. 环境要求

| 组件 | 版本 | 说明 |
|---|---|---|
| JDK | 21 | 项目用 Java 21 特性（`mvnw` 会自己找） |
| Maven | 3.9+ | 用仓库自带的 `./mvnw` 也行 |
| PostgreSQL | 17（带 pgvector） | 4 个业务库 + 向量扩展 |
| Redis | 7+ | 普通 Redis 即可 |
| Cassandra | 5.x | 聊天记忆 |
| Elasticsearch | 9.x（**必须装 IK 分词插件**） | 关键词召回 |
| RocketMQ | 5.3.x | 知识入库异步通道 |
| Nacos | 2.x | 服务注册发现 |
| SearXNG | 任意（**要开 JSON 输出**） | 联网搜索的降级出口（可选） |

> 中间件全可以用 Docker 起 —— 编排文件见 [`../../deploy/README.md`](../../deploy/README.md)。

---

## 2. 拉密钥

三个模型相关的 key，**两个是启动必需**：

| 变量 | 必需? | 不配会怎样 |
|---|---|---|
| `SMARTQA_AUTH_JWT_SECRET` | ✅ | 长度 < 32 字符 → **auth 启动直接失败**（鉴权一律强制，没有降级开关） |
| `DASHSCOPE_EMBEDDING_API_KEY` | ✅ | **应用启动失败**：「没有可用的 embedding API key」（向量模型是 RAG 的必需品） |
| `MINIMAX_API_KEY` | 看用哪个 provider | 默认 provider 是 MiniMax，不配就发不出消息 |

```bash
export SMARTQA_AUTH_JWT_SECRET='<至少 32 字符的随机串>'
export DASHSCOPE_EMBEDDING_API_KEY='<百炼的 key>'
export MINIMAX_API_KEY='<MiniMax 的 key>'
```

> 🔴 **密钥只走环境变量**。`application-local.yml` 不进 jar（pom 里排除了，防密钥进包），
> 仓库里也不放值。

---

## 3. 打包 + 建库 + 起服务

```bash
# 1) 打包（各模块产出 *-exec.jar）
mvn -DskipTests install

# 2) 建库 —— 项目没有 Flyway/Liquibase，DDL 必须手工执行
#    要建 4 个库：pg_chat / pg_catalog / pg_knowledge / pg_retrieval
#    怎么连库、怎么验表见 deploy/db/README.md

# 3) 起服务（9 个 JVM，日志落在 deploy/logs/）
bash deploy/start-all.sh
bash deploy/start-all.sh stop      # 全停
```

> ⚠️ **8088（auth）必须起**。网关有 `/v1/auth/** → lb://smartqa-auth`，
> 它没起时登录请求是 **503**（`lb://` 找不到实例）**不是 401**。

### 起的是哪些进程

| 进程 | 端口 | 角色 |
|---|---|---|
| gateway | 8080 | 入口 |
| auth | 8088 | 登录 |
| chat | 8082 | 对话编排 |
| retrieval | 8083 | 检索 |
| knowledge | 8084 | 知识库 api |
| knowledge-worker | 8087 | 向量化（同一个 jar 换主类） |
| memory | 8085 | 记忆 |
| catalog | 8086 | 目录 / 工具箱 |
| media | 8089 | 多模态 |

> ⚠️ **knowledge 与 knowledge-worker 是同一个 jar 的两个进程**，日志必须写**两个文件** ——
> 共用一个文件时 Windows 下第二个进程打不开（文件被占用）→ worker 静默起不来。
> `start-all.sh` 已经分开写了，别改回去。

---

## 4. 中间件

- **本机 Docker**：`cd /opt/docker-services && sudo docker compose --env-file .env up -d`
- **虚拟机**：见 [`../../deploy/README.md`](../../deploy/README.md)

中间件的编排、初始化、端口与验证都在那份文档里。

---

## 5. 验证起来了

```bash
for p in 8080 8082 8083 8084 8085 8086 8088 8089; do
  printf '%s -> %s\n' "$p" "$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:$p/actuator/health)"
done
```

全 200 就算起来了。8087（worker）不发布到宿主机，从宿主机 curl 不到是正常的 ——
看它的日志：`deploy/logs/knowledge-worker.log`。

---

## 相关

- 调接口：[`calling-api.md`](calling-api.md)
- 卡住了：[`troubleshooting.md`](troubleshooting.md)
- 架构：[`../architecture/`](../architecture/README.md)
