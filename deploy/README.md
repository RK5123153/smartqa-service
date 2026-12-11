# deploy/ —— smartqa-service 部署

> **本目录放的是「把 smartqa-service 跑起来」需要的东西**:中间件编排、DDL、启停脚本、容器外配置。
> 本文只讲**虚拟机(Ubuntu 24.04)上**的部署;本机开发见仓库根 `README.md`。

## 目录

| 文件 / 目录 | 是什么 |
|---|---|
| [`compose.middleware.yml`](compose.middleware.yml) | **中间件编排** —— 本项目用得上的中间件(含自动初始化任务) |
| [`docker-compose.services.yml`](docker-compose.services.yml) | **微服务编排** —— 8 个服务 + 1 个 worker |
| [`conf/`](conf/) | **容器外的配置文件** —— nginx / prometheus / grafana(仓库里是源,虚拟机上要复制过去) |
| [`db/`](db/README.md) | **DDL** —— 库结构的唯一真相 |
| `start-all.sh` | 本机一键启停 9 个 JVM(开发用,虚拟机上不用) |
| [`../tools/vm-compose.sh`](../tools/vm-compose.sh) | **远端操作入口** —— 从本机走 SSH 操作虚拟机上的中间件(本机不需要装 Docker) |
| `logs/` | 本机运行日志(开发用) |

---

## 1. 容器判定表

虚拟机上原本跑着一份**全量编排**(Cassandra / Redis Stack / SearXNG / PostgreSQL+pgvector /
Elasticsearch / WeKnora / RocketMQ / Nacos / Prometheus / Loki / Grafana / Zipkin / Alloy / Nginx),
那是多个项目共用的。本项目只用到其中一部分。

### 1.1 必需 —— 代码里直接依赖,缺了功能就不成立

| 容器 | 镜像 | 宿主机端口 | 用在哪 | 判定依据 |
|---|---|---|---|---|
| PostgreSQL + pgvector | `pgvector/pgvector:pg17` | 5432 | 主存储 + 向量表 | 7 个模块的 `spring.datasource.url`(网关不连库);检索侧用 Spring AI `PgVectorStore`(表 `t_vector_store`,HNSW + COSINE) |
| Redis | `redis/redis-stack:7.2.0-v18` | 6379 | token 吊销 / 登录防爆破 / 限流 | `RedisTokenRevocationStore`、`LoginAttemptGuard`、`RedisRateLimiter`。**只用普通 Redis 命令**,不用 RedisJSON/Search 模块 |
| Cassandra | `cassandra:5.0.4` | 9042 | 多轮对话上下文 | `smartqa-memory` 的 `spring.cassandra` + Spring AI `ChatMemoryRepository`,键空间 `smartqa_ai_robot`、表 `t_ai_chat_memory` |
| Elasticsearch + IK | `elasticsearch:9.4.2` | 9200 | 关键词召回(混合检索的第二路) | `EsChunkServiceImpl`:索引 `rag_chunk`,**建索引用 `ik_max_word`、查询用 `ik_smart`** |
| RocketMQ | `apache/rocketmq:5.3.2` | 9876 / 10911 | 知识入库的异步向量化 | `smartqa-knowledge` 的 producer/consumer,topic `smartqa-knowledge-md-ready`、tag `md-ready` |
| Nacos | `nacos/nacos-server:v2.5.1` | 8848 / 9848 / 9849 | 服务注册发现 | 8 个模块的 `spring.cloud.nacos.discovery`;**只用注册发现,不用配置中心** |
| Zipkin | `openzipkin/zipkin:3` | 9411 | 链路追踪 | 8 个模块的 `management.zipkin.tracing.endpoint` |
| Nginx | `nginx:1.27-alpine` | 80 / 443 | 前端静态资源 + 接口反代 | 部署前端 `dist` 时用。网关自己剥 `/api` 前缀,**直连 8080 也能用**,不是硬依赖 |

### 1.2 降级与可选 —— 代码零依赖,但值得留着

| 容器 | 角色 | 说明 |
|---|---|---|
| **SearXNG** | **联网搜索的降级出口** | 首选是 **MiniMax 服务端的 `web_search` 工具**(`app.models.minimax.web-search`)。厂商那条走不通时(模型不支持 / 厂商欠费限流),本服务改用 SearXNG 自己搜,结果照样进提示词、来源照样给前端。✅ **已接线**,工作方式见 §5.2 |
| Prometheus | 抓指标 | 代码暴露了 `/actuator/prometheus`。编排里走 `observability` profile,**默认不启动** |
| Grafana | 仪表盘 | 同上,数据源指向 Prometheus + Zipkin |
| Loki / Alloy | 收日志 | 没接。⚠️ Alloy 靠挂 `docker.sock` 采集容器日志,等于把宿主机 root 权限交给它;而优化后日志本来就落在宿主机 `./logs/<服务>`(§4 第 3 条),要用得改成 filelog 方式 |

### 1.3 这几个可选容器,到底要不要管

| 容器 | 现在是什么状态 | 你要做什么 |
|---|---|---|
| **Nginx** | ✅ **已接进编排,默认就启动** | 两件事:把前端 `dist` 当静态站点发出去、把接口请求转给网关 8080。**不用它也能跑** —— 前端直连 `http://<ip>:8080` 一样通(网关自己会剥 `/api` 前缀)。要用它就把前端构建产物拷到 `/opt/docker-services/nginx/html/` |
| **Prometheus** | ⚙️ 编排里有,**默认不启动** | 采集目标已经配好(8 个微服务的 `/actuator/prometheus`)。要开:`docker compose --profile observability up -d`,然后看 `http://<ip>:9090` |
| **Grafana** | ⚙️ 同上,跟着 Prometheus 一起开 | 数据源已配好(Prometheus + Zipkin)。看 `http://<ip>:3000`,默认账号 `admin` / 密码 `.env` 里的 `GRAFANA_ADMIN_PASSWORD` |
| **Loki / Alloy** | ❌ **没接,编排里也没有** | 只在你要「在 Grafana 里搜日志」时才需要。Alloy 采集日志要挂 `docker.sock`(等于把宿主机 root 权限给它),不安全;建议改成让 Alloy 直接读宿主机上的 `./logs/<服务>/*.log`(filelog),需要时再补一份配置 |

> 一句话:**业务功能只依赖 §1.1 那 7 类中间件**;Nginx 是「前端怎么上线」的选择题,
> Prometheus/Grafana 是「要不要看指标」的选择题,Loki/Alloy 是「要不要在网页里搜日志」的选择题。

### 1.4 不用 —— 别的项目,或本项目用不上

| 容器 | 为什么不用 |
|---|---|
| **WeKnora 全套**(app / frontend / docreader / postgres / redis) | 那是另一套独立的知识库系统。本项目的知识库是自研的:`smartqa-knowledge` + PGVector + ES,两者没有关系,连的是不同的库 |
| RedisInsight(8001) | 只是 Redis 的图形化控制台,不是依赖。精简编排里把它绑到 `127.0.0.1`,不占局域网端口 |

---

## 2. 拓扑与端口

```text
   浏览器 ──▶ Nginx :80 ──▶ 网关 :8080 ──▶ Nacos(取实例) ──▶ chat / retrieval / knowledge /
                    │                          │                       memory / catalog / auth / media
                    │ (前端 dist)              ▼
                    │                 ┌──────────────────────────────────────────┐
                    └────────────────▶│ PostgreSQL(4 库) · Redis · Cassandra      │
                                      │ Elasticsearch(rag_chunk) · RocketMQ       │
                                      │ Nacos(注册发现) · Zipkin(追踪)            │
                                      │ SearXNG(搜索降级出口)                     │
                                      └──────────────────────────────────────────┘
```

| 中间件 | 容器内地址 | 宿主机地址 |
|---|---|---|
| PostgreSQL | `pgvector:5432` | `192.168.100.101:5432` |
| Redis | `redis-stack:6379` | `192.168.100.101:6379` |
| Cassandra | `cassandra:9042` | `192.168.100.101:9042` |
| Elasticsearch | `elasticsearch:9200` | `192.168.100.101:9200` |
| RocketMQ NameServer | `rmqnamesrv:9876` | `192.168.100.101:9876` |
| RocketMQ Broker | `rmqbroker:10911` | `192.168.100.101:10911` |
| Nacos | `nacos:8848` | `192.168.100.101:8848` |
| Zipkin | `zipkin:9411` | `192.168.100.101:9411` |
| SearXNG | `searxng:8080` | `192.168.100.101:8888` |
| Nginx | `nginx:80` | `192.168.100.101:80` |

微服务端口:网关 `8080`、chat `8082`、retrieval `8083`、knowledge `8084`、
memory `8085`、catalog `8086`、knowledge-worker `8087`、auth `8088`、media `8089`。

> ⚠️ **中间件走宿主机 IP,不走容器名** —— 微服务编排里写的是 `192.168.100.101:xxxx`。
> 原因:应用容器在 `docker-services_services-network` 网络里,而中间件那份编排
> 与应用编排是两个 Compose 项目;用容器名要在同一个网络里解析,跨项目不可靠。
> 换机器 IP 时,**两个编排文件里的 IP 都要改**。
> (例外:Prometheus 抓微服务指标时用**容器名** —— 那台容器和微服务在同一张网络上。)

---

## 3. 部署步骤

### 3.1 前置

- Ubuntu 24.04,已装 Docker Engine 与 `docker compose` 插件
- 虚拟机固定 IP `192.168.100.101`(换机器要同步改所有编排文件里的 IP)
- 中间件目录 `/opt/docker-services/`,数据目录已存在(沿用原全量编排的路径)
- 属主:

```bash
# Elasticsearch 容器以 uid 1000 运行
sudo chown -R 1000:0 /opt/docker-services/elasticsearch
# RocketMQ 容器以 uid 3000 运行
sudo chown -R 3000:3000 /opt/docker-services/rocketmq/store \
                      /opt/docker-services/rocketmq/broker-logs \
                      /opt/docker-services/rocketmq/namesrv-logs
```

### 3.2 放编排与配置文件

```bash
cd /opt/docker-services

# 1) 备份原全量编排(要回滚就靠它)
sudo cp compose.yaml compose.yaml.full.bak

# 2) 用本项目的编排覆盖(仓库里的 deploy/compose.middleware.yml)
#    ⚠️ 项目名(name: docker-services)不能改 —— 微服务编排靠它引用的那个网络
sudo cp <仓库>/deploy/compose.middleware.yml compose.yaml

# 3) 复制容器外的配置文件
sudo mkdir -p prometheus grafana/provisioning/datasources nginx/html nginx/certs
sudo cp <仓库>/deploy/conf/prometheus/prometheus.yml prometheus/
sudo cp <仓库>/deploy/conf/grafana/provisioning/datasources/datasources.yml grafana/provisioning/datasources/
sudo cp <仓库>/deploy/conf/nginx/nginx.conf nginx/

# 4) RocketMQ 的 broker.conf —— brokerIP1 必须是客户端可达的地址
sudo mkdir -p rocketmq/store rocketmq/broker-logs rocketmq/namesrv-logs
#    文件不存在时 Docker 会建个同名目录,broker 就起不来

# 5) SearXNG 的配置目录(内容由 searxng-init 自动生成,这里只要目录)
sudo mkdir -p searxng/config searxng/data
```

### 3.3 写 .env(密钥唯一来源)

```bash
cd /opt/docker-services
sudo tee .env > /dev/null <<'EOF'
# ── 密钥(值自己填,别进版本库)────────────────────────────
# JWT 签名密钥:至少 32 字符,两个来源都没有 → auth 启动直接失败
SMARTQA_AUTH_JWT_SECRET=<至少 32 字符的随机串>
# 百炼向量模型的 key:缺了应用启动失败(RAG 的必需品)
DASHSCOPE_EMBEDDING_API_KEY=<百炼 key>

# ── 中间件密码 ─────────────────────────────────────────
# PostgreSQL:中间件与应用侧读的是同一个变量,别分两处改
POSTGRES_PASSWORD=postgres
# Redis 密码:**留空 = 不设密码**(应用侧也不发 AUTH,两边一致);
#   填上 = Redis 加 requirepass,应用侧自动带上 AUTH。
#   ⚠️ 这台 Redis 是多个项目共用的,开密码前先确认别的项目怎么连的(§5.1)
#   ⚠️ 密码不能含空格和通配符(REDIS_ARGS 按空格切分)
#   ⚠️ 下面这个是**本机学习环境**的弱口令,仓库是 public —— 别在别的机器上照抄
REDIS_PASSWORD=123456
# Grafana 管理员密码(只在 observability profile 启动时用)
GRAFANA_ADMIN_PASSWORD=admin

# ── 联网搜索的降级通道 ──────────────────────────────────
# 厂商的联网搜索(MiniMax 的 web_search)走不通时,改用 SearXNG 自己搜
# 关掉 = 行为跟以前一模一样(模型不支持就 400,厂商失败就报错)
SEARXNG_ENABLED=true
SEARXNG_BASE_URL=http://192.168.100.101:8888
EOF
sudo chmod 600 .env
```

### 3.4 起中间件

```bash
cd /opt/docker-services
sudo docker compose --env-file .env config    # 先校验,比启动后再翻日志快
sudo docker compose --env-file .env up -d
sudo docker compose --env-file .env ps
```

> ⚠️ **一次性初始化容器的 `Exited (0)` 是正常的**,不是异常:
> `pg-init`(建 4 个库)、`nacos-init`(建命名空间 smartqa)、`es-index-init`(预建 `rag_chunk`
> 索引)、`es-plugin-init`(装 IK 插件)、`searxng-init`(生成 settings.yml)——
> 它们跑完就退出。`docker compose ps -a` 能看到它们的状态。

> ⚠️ **覆盖不会删掉别的容器**。Compose 只管编排文件里有的服务 —— WeKnora 全套、
> Loki、Alloy 仍在跑(它们属于别的项目)。要停见 §7。
>
> ⚠️ **数据目录沿用原相对路径**(`cassandra/data`、`redis-stack/data`、`pgvector/data`、
> `elasticsearch/data`、`rocketmq/*`),重建容器不碰目录里的东西。

### 3.5 起微服务

```bash
# 1) 打全量包
mvn -DskipTests install

# 2) 编排文件 + jar + 数据目录放同一个目录
#    (编排里挂的是 ./jars/*.jar、./logs/<服务>、./data)
mkdir -p /opt/smartqa/{jars,logs,data}
cp deploy/docker-compose.services.yml /opt/smartqa/
cp <各模块>/target/*-exec.jar /opt/smartqa/jars/

# 3) 用**同一个 .env**(密钥只有一份)
cd /opt/smartqa
sudo docker compose --env-file /opt/docker-services/.env \
  -f docker-compose.services.yml up -d
sudo docker compose --env-file /opt/docker-services/.env \
  -f docker-compose.services.yml ps
```

> 🔴 **JWT 密钥必须注入**。两个来源都没有(或短于 32 字符)→ **启动直接失败**,
> 没有降级开关可退(2026-12-09 起鉴权一律强制)。同一把密钥所有服务都要能读到。
> `DASHSCOPE_EMBEDDING_API_KEY` 同样是**启动必需**(向量模型是 RAG 的必需品,
> 缺了启动就失败,不是等到上传文件才报 401)。
>
> ⚠️ `jars/`、`logs/`、`data/` 都是相对**编排文件所在目录**解析的,
> 所以 jar 和编排文件必须放同一个目录。

### 3.6 应用 DDL

DDL 在 [`db/`](db/README.md),**手工执行**(项目没有 Flyway/Liquibase)。
每个文件属于哪个库,`db/README.md` 的表里有写。虚拟机上执行:

```bash
cd /opt/docker-services
for f in 10_catalog_agent 11_catalog_toolbox; do
  sudo docker compose exec -T pgvector psql -U postgres -d pg_catalog < /path/to/$f.sql
done
for f in 20_chat_artifact 21_chat_automation 40_memory_org 50_auth_user; do
  sudo docker compose exec -T pgvector psql -U postgres -d pg_chat < /path/to/$f.sql
done
sudo docker compose exec -T pgvector psql -U postgres -d pg_knowledge < /path/to/30_knowledge_folder.sql
```

> 🔴 **没建表 = 接口 500 = 部署不算完成。**
> `60_user_id_unify.sql` 有前置条件,**本轮不执行**(见文件头)。
> `t_vector_store` 向量表不用手工建 —— Spring AI 的 PgVectorStore 会自己建(幂等)。

### 3.7 日常运维入口:tools/vm-compose.sh

上面几步都是「登录虚拟机再敲命令」。`tools/vm-compose.sh` 把它们封成一条命令,
**从本机走 SSH 操作虚拟机,本机不需要装 Docker**:

```bash
bash tools/vm-compose.sh ps            # 容器状态
bash tools/vm-compose.sh doctor        # 一键体检:状态 + 退出码 + 接口探活 + IK 插件
bash tools/vm-compose.sh init-status   # 5 个一次性容器的退出码(0 = 成功)
bash tools/vm-compose.sh config        # 校验编排(改完先跑这个)
bash tools/vm-compose.sh up            # 拉起
bash tools/vm-compose.sh up --profile observability
bash tools/vm-compose.sh logs -f cassandra
bash tools/vm-compose.sh exec pgvector psql -U postgres -d pg_catalog
bash tools/vm-compose.sh deploy        # 把 deploy/ 的编排与配置拷到虚拟机并校验
bash tools/vm-compose.sh shell         # 交互式登录
```

连接参数用环境变量覆盖:`SMARTQA_VM_HOST` / `SMARTQA_VM_USER` / `SMARTQA_VM_PORT` /
`SMARTQA_VM_DIR` / `SMARTQA_VM_KEY`(默认走 `~/.ssh/id_ed25519_kepler_d152f246` 免密)。

> 🔴 **别在 Windows 上直接 `docker compose -f deploy/compose.middleware.yml`**:
> 本机没有 Docker 引擎;就算装上,compose 会把 `./elasticsearch/plugins` 这类相对路径
> 解析成 **Windows 绝对路径**再发给远端 daemon —— 远端会新建一个空目录挂过去,
> **把虚拟机上已装好的 IK 插件遮掉**,`ik_max_word` 直接 not found。
> 编排文件永远只存在于虚拟机上,本机这份是**要拷过去的源文件**。

---

## 4. 本次优化了什么

对照虚拟机上原来那份全量编排,这次改掉的问题(每条都标了改在哪):

| # | 问题 | 原来 | 现在 |
|---|---|---|---|
| 1 | 🔴 **知识库文件跨容器读不到** | `knowledge`(api)与 `knowledge-worker` 各写各的 `./data`,两个容器文件系统不通 | 两者挂**同一个宿主机目录** `./data:/app/data`。worker 是从本地磁盘读 api 传过来的文件(`MdVectorizeService#readDocuments`),不通 = 向量化必失败 |
| 2 | 🔴 **上传文件 / 生成物重建即丢** | 落在容器临时层 | `./data:/app/data`(knowledge / chat / memory / media 挂同一个) |
| 3 | **日志在容器临时层** | `LOG_DIR` 没设 → `./logs` 写在容器里,重建就没 | 命令行加 `-DLOG_DIR=/app/logs` + 挂 `./logs/<服务>`,按服务分目录 |
| 4 | 🔴 **Redis 一开密码应用就废** | 应用侧 `spring.data.redis` **没有 password 字段** | 7 个模块加 `password: ${REDIS_PASSWORD:}`(空 = 不发 AUTH);Redis 侧用 `${REDIS_PASSWORD:+ --requirepass ...}` 条件展开 —— **两边读同一个 `.env`,天然一致** |
| 5 | **PostgreSQL 密码写死** | `POSTGRES_PASSWORD: "postgres"` | 改成 `${POSTGRES_PASSWORD:-postgres}`,与中间件同源 |
| 6 | **4 个业务库要手工建** | 手工 `createdb` | `pg-init` 一次性容器自动建(幂等,已存在就跳过) |
| 7 | **Nacos 命名空间要手工建** | 手工在控制台建 | `nacos-init` 自动建 ID 为 `smartqa` 的命名空间 |
| 8 | **ES 索引要等第一次入库才建** | 首次写文件时才建,IK 没装的话那时才炸 | `es-index-init` 预建 `rag_chunk`(映射与 `EsChunkServiceImpl` 一致),**IK 没装会当场报错**而不是等到用户传文件 |
| 9 | **网关启动不等依赖就绪** | `depends_on` 只等 started | 9 个服务都加 healthcheck,网关 `depends_on: service_healthy`,起完就是能用的 |
| 10 | **ES 地址靠 yml 默认值** | 写死 `192.168.100.101`,换机器静默连错 | 微服务编排显式注入 `ELASTICSEARCH_URIS` |
| 11 | **Zipkin 全采样写死** | `probability: 1.0` | `${TRACING_SAMPLING_PROBABILITY:1.0}`,生产可调 |
| 12 | 🔴 **nginx.conf 指向别的项目** | 上游 `8081`、location 里没有本项目的路径 | `deploy/conf/nginx/nginx.conf`:上游 **8080**、覆盖 `/api` + `/v1` + 网关的旧路径别名、SSE 关缓冲 |
| 13 | **Prometheus 的 job 是别的项目** | `xiaoha-services`,`targets: []` | `deploy/conf/prometheus/prometheus.yml`:8 个服务按**容器名**采 |
| 14 | **Nacos 用 hostname 模式** | `PREFER_HOST_MODE: hostname` → 客户端要解析容器 hostname 才连得上 9848 | 改成 `ip`,同网络的容器直连容器内网 IP |
| 15 | **RedisInsight 暴露在局域网** | `8001:8001` 且无登录认证 | 绑 `127.0.0.1`,别的机器走 SSH 端口转发 |
| 16 | **联网搜索没有第二条路** | 模型不支持服务端搜索 → 直接 400;厂商欠费限流 → 整个请求报错 | 接上 SearXNG 降级通道:两条路都走不通时改用自建搜索,搜不到照样报错(见 §5.2) |
| 17 | 🔴 **初始化容器的 shell 变量被吃空** | 新编排初版在 `command` 里直接写 `$db` / `$CFG` / `$secret` —— **Compose 在容器启动前就做变量插值**,单个 `$` 被当成「引用编排里的变量」,渲染成空串 | 全部改成 `$$db` / `$$CFG` / `$$secret`(Compose 渲染成字面的 `$`,shell 才拿得到)。不修的话 `pg-init` 建库语句变成 `CREATE DATABASE `(空名)、`searxng-init` 变成 `cat > ""` 直接失败 —— 而 SearXNG 依赖它 `service_completed_successfully`,**SearXNG 会永远起不来** |

---

## 5. 两个要人决定的接线

### 5.1 Redis 密码要不要开

密码**只有一个来源**:`.env` 里的 `REDIS_PASSWORD`。

| `.env` | Redis 端 | 应用端 | 结果 |
|---|---|---|---|
| 留空 | 不设 requirepass | `password:` 为空 → 不发 AUTH | 与现在一致,别的项目不受影响 |
| 填上 | 加 `--requirepass <密码>` | `password:` 有值 → 发 AUTH | 本项目正常;**这台 Redis 是共用的,别的项目会撞 NOAUTH** |

> ⚠️ 密码**不能含空格和通配符** —— `REDIS_ARGS` 在镜像入口脚本里是不带引号展开的,
> 按空格切分,含空格会被拆成两个参数。

### 5.2 SearXNG 降级是怎么工作的

**首选永远是厂商的联网搜索**。`networkSearch=true` 时:

| 情况 | 走哪条路 | 结果 |
|---|---|---|
| 模型/provider 支持服务端搜索(MiniMax、百炼) | 厂商的 `web_search` | 与以前完全一样 |
| 模型/provider **不支持**服务端搜索 | 🔄 **降级到 SearXNG** | 以前是直接 400「模型不支持联网搜索」,现在照常出答案 |
| 厂商那条**在流里失败**(欠费 / 限流) | 🔄 **降级到 SearXNG** | 以前是整个请求报错,现在用 SearXNG 的结果重发一次 |
| SearXNG 也搜不到 / 连不上 | ❌ 报错 | **不会装作「搜过了」** —— 那会让用户拿到模型的过时知识还以为那是联网查来的 |

降级是怎么落地的:

- 搜索由**本服务自己发起**(`SearxngClient` → `GET /search?q=...&format=json`),
  命中的标题/链接/摘要拼进本轮提问前面(格式与知识库检索那段一致:编号 + 出处),
  模型照着编号引用。
- 命中结果的**来源**照常以 `event: source` 发给前端(厂商那条走不通时才有;
  厂商那条在流里失败才降级的那种,流已经开始发了,来源来不及发,但链接在提示词里)。
- ⚠️ 厂商那条在流里失败时的降级,**只在「一个字都还没吐」时才重发** ——
  吐过一半再重发,前端会看到「半截旧答案 + 完整新答案」叠在一起。
- 降级**最多一次**:降级完还失败就报原来那个错(厂商的错更有信息量:
  「额度不足」比「SearXNG 连不上」更能说明问题)。

开关(在 `.env` 里,编排已经注给了 smartqa-chat):

```env
# 降级通道开关。关掉 = 行为跟以前一模一样(不支持就 400,厂商失败就报错)
SEARXNG_ENABLED=true
# SearXNG 的地址(与中间件编排里那个 searxng 服务一致)
SEARXNG_BASE_URL=http://192.168.100.101:8888
```

对应代码:`smartqa-chat` 的 `SearxngClient`(协议)/ `SearxngWebSearch`(降级编排)/
`ChatCompletionService`(两条触发路径),配置在 `app.searxng.*`(`application-common.yml`)。

> ⚠️ SearXNG 的引擎集合是**按当前网络实测**挑的(官方默认启用的 106 个引擎在目标网络下
> 全部不可达)。换网络要重挑,改 `compose.middleware.yml` 里 `searxng-init` 的 `usable` 集合。
>
> ⚠️ 降级搜的是**用户这一轮的原话**当查询词 —— 模型改写过的查询词没传过来,
> 所以搜得准不准不如厂商那条(厂商是模型自己决定搜什么)。这是自建通道的固有差距。

---

## 6. 验证

### 6.1 中间件

```bash
cd /opt/docker-services
docker compose ps                    # 常驻服务全 Up ... (healthy)
docker compose ps -a                 # init 容器是 Exited (0) —— 正常,不是异常

docker compose exec pgvector psql -U postgres -d pg_chat -c '\l'   # 4 个库都在
# Redis 开了密码时 redis-cli 要带 -a(密码在容器环境变量里)
docker compose exec redis-stack sh -c 'redis-cli ${REDIS_PASSWORD:+-a "$REDIS_PASSWORD"} ping'   # PONG
docker compose exec cassandra nodetool status | head -3           # UN = 正常
curl -s "http://127.0.0.1:9200/_cluster/health?pretty"            # green
curl -s "http://127.0.0.1:9200/_cat/indices?v"                    # rag_chunk 在
curl -s -o /dev/null -w 'nacos %{http_code}\n' http://127.0.0.1:8848/nacos/v1/console/health/readiness
curl -s -o /dev/null -w 'zipkin %{http_code}\n' http://127.0.0.1:9411/health
curl -s -o /dev/null -w 'searxng %{http_code}\n' 'http://127.0.0.1:8888/search?q=test&format=json'
docker compose exec rmqbroker sh /home/rocketmq/rocketmq-5.3.2/bin/mqadmin \
  brokerStatus -n rmqnamesrv:9876 -b 192.168.100.101:10911 | head -10
```

ES 的 IK 分词效果:

```bash
curl -s -X POST "http://127.0.0.1:9200/_analyze" -H "Content-Type: application/json" \
  -d '{"analyzer":"ik_smart","text":"小哈星球的项目实战专栏用了 Redisson 分布式锁"}'
```

`ik_smart` 能返回分词结果 = 插件装对了(词典齐全)。报 `Main Dict not found`
= 词典文件没拷进插件目录,见 `compose.middleware.yml` 里 `es-plugin-init` 的注释。

### 6.2 微服务

```bash
cd /opt/smartqa
docker compose --env-file /opt/docker-services/.env \
  -f docker-compose.services.yml ps          # 9 个容器都 Up(healthy)

for p in 8080 8082 8083 8084 8085 8086 8088 8089; do
  printf '%s -> %s\n' "$p" "$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:$p/actuator/health)"
done
```

> ⚠️ **8088(auth)必须有**。网关有 `/v1/auth/** → lb://smartqa-auth`,
> 它没起时登录请求是 **503**(lb 找不到实例)**不是 401**。
> 其余 8 个全绿而 8088 不绿 = 登录整体不可用。
>
> ⚠️ **8087(knowledge-worker)没有发布到宿主机**(编排里它没有 `ports:`),
> 从宿主机 curl 不到是正常的。要看它的日志:
> `docker compose -f docker-compose.services.yml logs -f knowledge-worker`。

### 6.3 端到端

```bash
# 1) 登录拿 token
TOKEN=$(curl -s -X POST http://192.168.100.101:8080/v1/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"<用户名>","password":"<密码>"}' | python -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")

# 2) 带 token 提问(走 chat → retrieval → pgvector/ES → memory)
curl -N -X POST http://192.168.100.101:8080/v1/chat/completions \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"message":"你好"}'
```

带 token 的请求返回 200 且有 SSE 流 = 全链路通(鉴权 → 网关 → 编排 → 检索 → 记忆)。

**单独验降级通道**(用一个**不支持联网搜索**的模型 —— `deepseek` 就支持不了):

```bash
curl -N -X POST http://192.168.100.101:8080/v1/chat/completions \
  -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"message":"最近一次 SpaceX 发射是什么时候?","model":"deepseek","networkSearch":true}'

# 日志里应该能看到降级记录(「厂商联网搜索不可用 → 改走 SearXNG 降级通道」)
sudo docker compose -f /opt/smartqa/docker-compose.services.yml logs chat | grep -i searxng
```

> ⚠️ 以前这个请求是 **400「模型不支持联网搜索」**;现在应该照常出答案,
> 并且前端能收到 `event: source`(降级搜到的来源)。
> 若日志里是「SearXNG 降级通道也失败」→ 去查 SearXNG 本身:
> `curl "http://127.0.0.1:8888/search?q=test&format=json"` 能不能出 JSON。

> ⚠️ 登录响应里 `mustChangePassword=true` 的话,**必须先改密**:
> 初始密码没改时只放行 `/v1/auth/password`、`/v1/auth/me`、`/v1/auth/logout`,
> 别的端点全被拦。
>
> 🔴 **知识库专项验证**(最容易出问题的一环,一定要单独验):
> 上传一个文件 → 等 worker 向量化 → 在 ES 里能看到 `rag_chunk` 的新块 →
> 提问能命中。worker 的日志里出现「文件不存在」= §4 第 1 条那个坑(卷没挂对)。

---

## 7. 与全量编排的关系

用本项目的编排覆盖 `/opt/docker-services/compose.yaml` 之后:

| 容器 | 状态 | 处置 |
|---|---|---|
| cassandra5 / redis-stack / pgvector2 / es9 / rmqnamesrv / rmqbroker / nacos / zipkin / searxng / nginx | **重建**(配置精简) | 数据目录不变,数据不丢 |
| es-plugin-init / pg-init / nacos-init / es-index-init / searxng-init | 重建(一次性任务) | 跑完 Exited (0) |
| prometheus / grafana | **不会启动**(在 `observability` profile 里) | 要用:`docker compose --profile observability up -d` |
| weknora-app / weknora-frontend / weknora-docreader / weknora-postgres / weknora-redis | 仍在跑 | 停:`docker stop $(docker ps -q --filter "name=weknora-")` |
| loki / alloy | 仍在跑 | 本项目没配采集目标,留着也没数据;停:`docker stop loki alloy` |

> ⚠️ **别对全量编排执行 `docker compose down`** —— 那会把 WeKnora 等别的项目一起停掉。
> 需要停某一类服务时,先 `docker ps` 确认容器名,再单独 `docker stop`。

---

## 8. 备份 / 回滚 / 卸载

### 8.1 备份

```bash
cd /opt/docker-services
sudo tar czf backup/pg-$(date +%F).sql.gz \
  <(sudo docker compose exec -T pgvector pg_dumpall -U postgres)
```

Cassandra 用节点快照(不停机):

```bash
sudo docker compose exec cassandra nodetool snapshot -t mysnapshot
# 快照落在容器内 /var/lib/cassandra/data/snapshots → 宿主机 cassandra/data/snapshots
```

**知识库原文件**在 `/opt/smartqa/data/customer-service/`(宿主机上的共享卷),
`/opt/smartqa/data` 整个目录要备份 —— ES 里的块能重建,原文件重建不了。

ES 的索引可以直接重建(数据来自 PGVector + 业务库),不必备份;RocketMQ 的消息
不备份(重新上传文件即可重新入队)。

### 8.2 回滚中间件

```bash
cd /opt/docker-services
sudo cp compose.yaml.full.bak compose.yaml
sudo docker compose up -d
```

### 8.3 卸载(⚠️ 不可逆)

```bash
cd /opt/docker-services
sudo docker compose down                 # 删容器和默认网络
sudo docker volume rm docker-services_nacos-data docker-services_nacos-logs
sudo rm -rf /opt/docker-services         # ⚠️ 连同全部数据目录一起删,执行前确认已备份
sudo rm -rf /opt/smartqa/data /opt/smartqa/logs   # ⚠️ 知识库原文件在这里
```

---

## 9. 相关文档

| 想看什么 | 去哪 |
|---|---|
| 接口清单(前端接入) | [`docs/api/endpoints.md`](../docs/api/endpoints.md) |
| 路径规范 + old→new 映射 | [`docs/api/paths.md`](../docs/api/paths.md) |
| 字段口径 / 错误码 | [`docs/api/contract.md`](../docs/api/contract.md) |
| 鉴权与身份 | [`docs/api/auth.md`](../docs/api/auth.md) |
| 架构与业务流程 | [`docs/architecture/`](../docs/architecture/README.md) / [`docs/business/`](../docs/business/README.md) |
| 服务 / 端口 / 运维坑 | [`docs/architecture/services.md`](../docs/architecture/services.md) |
| 建库(DDL / 连库 / 验表) | [`db/README.md`](db/README.md) |
| 本机开发启停 | [`start-all.sh`](start-all.sh) |
