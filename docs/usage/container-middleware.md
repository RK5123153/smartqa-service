# 中间件容器编排 —— smartqa-service

> 中间件跑在虚拟机 `192.168.100.101` 上,Compose 项目名 `docker-services`,项目目录 `/opt/docker-services`。
>
> **本文只讲「每个容器是干什么的、配置项为什么这么设、坑在哪」。**
> 编排文件的**全文在 [`deploy/compose.middleware.yml`](../../deploy/compose.middleware.yml)**,本文不复制 —— 那是机器可读的真源,拷到虚拟机上的就是它。改配置改那边。

| 要什么 | 去哪拿 |
|---|---|
| **中间件编排**(完整 compose,真源) | [`deploy/compose.middleware.yml`](../../deploy/compose.middleware.yml) |
| **容器外的配置文件**(prometheus / nginx / grafana) | [`deploy/conf/`](../../deploy/conf/) |
| **部署步骤、验证、备份回滚** | [`deploy/README.md`](../../deploy/README.md) |
| **日常运维入口**(从本机走 SSH 操作虚拟机) | [`tools/vm-compose.sh`](../../tools/vm-compose.sh) |
| **微服务编排**(8 个服务 + 1 个 worker) | [`deploy/docker-compose.services.yml`](../../deploy/docker-compose.services.yml) |
| **通用版**(全量中间件栈的通用部署教程:装 Docker、镜像加速、netplan 静态 IP、ufw) | 本机 `claudeAIGC/ubuntu-docker-compose-deploy-cnblogs.md`（**在仓库外**,GitHub 上看不到） |

## <a id="sec-toc"></a>目录

- [1. 这套编排包含什么](#sec-1)
- [2. 虚拟机目录结构](#sec-2)
- [3. 编排文件在哪、怎么改](#sec-3)
- [4. 逐服务说明](#sec-4)
  - [4.1 Cassandra](#sec-4-1)
  - [4.2 Redis Stack](#sec-4-2)
  - [4.3 PostgreSQL + pgvector](#sec-4-3)
  - [4.4 Elasticsearch + IK 分词](#sec-4-4)
  - [4.5 RocketMQ](#sec-4-5)
  - [4.6 Nacos](#sec-4-6)
  - [4.7 SearXNG](#sec-4-7)
  - [4.8 Zipkin](#sec-4-8)
  - [4.9 Prometheus 与 Grafana](#sec-4-9)
  - [4.10 Nginx](#sec-4-10)
  - [4.11 跨服务约定](#sec-4-11)
- [5. .env（密钥唯一来源）](#sec-5)
- [6. 启动](#sec-6)
- [7. 验证](#sec-7)
  - [7.1 Cassandra](#sec-7-1)
  - [7.2 Redis](#sec-7-2)
  - [7.3 SearXNG](#sec-7-3)
  - [7.4 PostgreSQL](#sec-7-4)
  - [7.5 Elasticsearch](#sec-7-5)
  - [7.6 RocketMQ 与 Nacos](#sec-7-6)
  - [7.7 一次性初始化容器](#sec-7-7)
  - [7.8 可观测性组件](#sec-7-8)
  - [7.9 资源占用](#sec-7-9)
- [8. 常用命令速查](#sec-8)
- [9. 服务访问信息](#sec-9)
- [10. 一次性初始化容器](#sec-10)

---

## <a id="sec-1"></a>1. 这套编排包含什么

从虚拟机上那份全量编排里裁出来的「本项目用得上的那部分中间件」。每一类为什么留、为什么删,见 [`deploy/README.md`](../../deploy/README.md) 的「容器判定表」。

| 服务 | 容器名 | 镜像 | 宿主机端口 | 数据目录 | 为什么需要 |
|------|--------|------|------------|----------|------------|
| Cassandra | cassandra5 | cassandra:5.0.4 | 9042 | `cassandra/data` | 多轮对话的上下文滚动窗口 |
| Redis Stack | redis-stack | redis/redis-stack:7.2.0-v18 | 6379、8001（仅回环） | `redis-stack/data` | 令牌吊销 / 登录防爆破 / 限流 |
| PostgreSQL + pgvector | pgvector2 | pgvector/pgvector:pg17 | 5432 | `pgvector/data` | 主存储：4 个业务库 + 向量列 |
| 建业务库（一次性） | pg-init | pgvector/pgvector:pg17 | 无 | 无 | 建 `pg_chat` / `pg_catalog` / `pg_knowledge` / `pg_retrieval` |
| Elasticsearch + IK | es9 | elasticsearch:9.4.2 | 9200 | `elasticsearch/data` | RAG 的关键词召回那一路 |
| 装 IK 插件（一次性） | es-plugin-init | elasticsearch:9.4.2 | 无 | `elasticsearch/plugins` | 分词插件与词典 |
| 建 rag_chunk 索引（一次性） | es-index-init | elasticsearch:9.4.2 | 无 | 无 | 预建索引,映射与 `EsChunkServiceImpl#ensureIndex` 一致 |
| RocketMQ NameServer | rmqnamesrv | apache/rocketmq:5.3.2 | 9876 | `rocketmq/namesrv-logs` | 知识入库的异步通道 |
| RocketMQ Broker | rmqbroker | apache/rocketmq:5.3.2 | 10909、10911、10912 | `rocketmq/store` | 同上 |
| Nacos | nacos | nacos/nacos-server:v2.5.1 | 8848、9848、9849 | 命名卷 `nacos-data` | 服务注册发现（本项目只用注册,不用配置中心） |
| 建命名空间（一次性） | nacos-init | nacos/nacos-server:v2.5.1 | 无 | 无 | 建 ID 为 `smartqa` 的命名空间 |
| SearXNG | searxng | searxng/searxng:2026.7.2-67973783d | 8888 | `searxng/config` | 联网搜索的**降级出口** |
| 生成 SearXNG 配置（一次性） | searxng-init | searxng/searxng:2026.7.2-67973783d | 无 | `searxng/config` | 生成 `settings.yml` 与随机 `secret_key` |
| Zipkin | zipkin | openzipkin/zipkin:3 | 9411 | 无 | 链路追踪 |
| Prometheus | prometheus | prom/prometheus:v3.0.1 | 9090 | 命名卷 `prom-data` | 指标采集（observability profile） |
| Grafana | grafana | grafana/grafana:11.5.2 | 3000 | 命名卷 `grafana-data` | 仪表盘（observability profile） |
| Nginx | nginx | nginx:1.27-alpine | 80、443 | `nginx/html` | 边缘入口：前端静态资源 + 接口反代 |

---

## <a id="sec-2"></a>2. 虚拟机目录结构

```text
/opt/docker-services/
├── compose.yaml           # 编排文件（= deploy/compose.middleware.yml）
├── .env                   # 密钥与密码，chmod 600，不进版本库
├── cassandra/
│   ├── data/              # 挂载到容器 /var/lib/cassandra
│   └── logs/              # 挂载到容器 /var/log/cassandra
├── redis-stack/
│   └── data/              # 挂载到容器 /data
├── pgvector/
│   └── data/              # 挂载到容器 /var/lib/postgresql/data
├── elasticsearch/
│   ├── data/              # 挂载到容器 /usr/share/elasticsearch/data，属主 1000:0
│   └── plugins/           # 挂载到容器 /usr/share/elasticsearch/plugins，IK 插件与词典
├── rocketmq/
│   ├── broker.conf        # 挂载到容器 /home/rocketmq/rocketmq-5.3.2/conf/broker.conf
│   ├── store/             # 挂载到容器 /home/rocketmq/store，属主 3000:3000
│   ├── broker-logs/       # 挂载到容器 /home/rocketmq/logs，属主 3000:3000
│   └── namesrv-logs/      # 挂载到容器 /home/rocketmq/logs，属主 3000:3000
├── searxng/
│   ├── config/            # 挂载到容器 /etc/searxng，settings.yml 由 searxng-init 生成
│   └── data/              # 挂载到容器 /var/cache/searxng
├── prometheus/            # 放 prometheus.yml
├── grafana/
│   └── provisioning/
│       └── datasources/   # 放 datasources.yml
└── nginx/
    ├── nginx.conf         # 挂载到容器 /etc/nginx/nginx.conf
    ├── html/              # 挂载到容器 /usr/share/nginx/html，放前端构建产物
    └── certs/             # 挂载到容器 /etc/nginx/certs
```

属主要先改对,否则容器起来就反复重启:

```bash
# Elasticsearch 容器以 uid 1000 运行
sudo chown -R 1000:0 /opt/docker-services/elasticsearch
# RocketMQ 容器以 uid 3000 运行
sudo chown -R 3000:3000 /opt/docker-services/rocketmq/store \
                      /opt/docker-services/rocketmq/broker-logs \
                      /opt/docker-services/rocketmq/namesrv-logs
```

---

## <a id="sec-3"></a>3. 编排文件在哪、怎么改

真源在仓库里:**[`deploy/compose.middleware.yml`](../../deploy/compose.middleware.yml)**。改完拷到虚拟机:

```bash
# 从本机(走 SSH,本机不需要装 Docker)
bash tools/vm-compose.sh deploy      # 拷编排 + conf,并校验

# 或手工
scp deploy/compose.middleware.yml root@192.168.100.101:/opt/docker-services/compose.yaml
```

改完先校验再启动 —— 比启动后再翻日志快得多:

```bash
cd /opt/docker-services
sudo docker compose --env-file .env config    # 语法/字段写错会直接报错
```

⚠️ **compose 里 command 里的 shell 变量必须写成 `$$变量`**:Compose 在**容器启动前**就做变量插值,
单个 `$` 被当成「引用编排里的变量」而替换成空串。不写 `$$` 的话 `pg-init` 的建库语句会变成
`CREATE DATABASE `（空名）、`searxng-init` 会变成 `cat > ""` 直接失败 —— 而 SearXNG 依赖它
`service_completed_successfully`,**SearXNG 会永远起不来**。
**判据:`docker compose config` 输出里出现 `The "X" variable is not set` 告警 = 编排里有裸 `$`。**

⚠️ **别在 Windows 上直接 `docker compose -f deploy/compose.middleware.yml`**:本机没有 Docker 引擎;
就算装上,compose 会把 `./elasticsearch/plugins` 这类相对路径解析成 **Windows 绝对路径**再发给远端
daemon —— 远端会新建空目录挂过去,**把虚拟机上已装好的 IK 插件遮掉**,`ik_max_word` 直接 not found。
编排文件永远只存在于虚拟机上,本机这份是**要拷过去的源文件**。

---

## <a id="sec-4"></a>4. 逐服务说明

### <a id="sec-4-1"></a>4.1 Cassandra

**用途**:多轮对话的上下文滚动窗口。`smartqa-memory` 把每轮对话快照写进 keyspace `smartqa_ai_robot`、
表 `t_ai_chat_memory`（框架自动建,`initialize-schema: true`）。键空间与表名在 `application-common.yml`
里定的,**大小写敏感、只能用小写**。

| 配置项 | 取值 | 为什么 |
|---|---|---|
| `MAX_HEAP_SIZE` | `1G` | 镜像内不含 `-Xmx`,堆上限只能由该变量决定 |
| `MAX_DIRECT_MEMORY_SIZE` | `256M` | 堆外直接内存,不设默认取物理内存的四分之一 |
| `CASSANDRA_CLUSTER_NAME` | `cassandra-cluster` | 集群名 |
| `CASSANDRA_DC` | `datacenter1` | **必须与应用端一致**:应用侧 `CASSANDRA_LOCAL_DATACENTER` 默认就是 `datacenter1` |
| `CASSANDRA_RACK` | `rack1` | 机架 |

**坑**

- ⚠️ **不挂载 `/etc/cassandra`** —— 镜像入口脚本会就地改写镜像内的配置,挂载后会被宿主机上的旧配置覆盖。
- 容器内存总占用落在 **2～3 GB**(堆 1G + 直接内存 256M + 元空间与代码缓存 ~250M + 线程栈与本地内存 ~200M +
  键缓存 51 MiB 与计数器缓存 25 MiB)。`docker stats` 显示十几 GB 就是 `MAX_HEAP_SIZE` 没生效。
- 单节点场景下 `Unable to gossip with any peers` 属于正常输出,不用管。

**端口与数据**:9042；`cassandra/data`、`cassandra/logs`。

---

### <a id="sec-4-2"></a>4.2 Redis Stack

**用途**:令牌吊销（`RedisTokenRevocationStore`,登出/改密后作废 token）、登录失败计数与锁定
（`LoginAttemptGuard`）、限流（`RedisRateLimiter`）。

用的都是普通 Redis 命令（`RedisTemplate` / `StringRedisTemplate`）,**不依赖** RedisJSON / Search /
Timeseries 模块 —— 换普通 `redis` 镜像也能跑。这里沿用 Redis Stack 只是为了跟虚拟机上已跑起来的那套
**数据目录同名**（`redis-stack/data`),换镜像不动存量数据。

| 配置项 | 取值 | 为什么 |
|---|---|---|
| `REDIS_ARGS` | `--appendonly yes${REDIS_PASSWORD:+ --requirepass ${REDIS_PASSWORD}}` | 镜像入口脚本**不认** `REDIS_PASSWORD`,只能靠 `REDIS_ARGS` 传。`${VAR:+ ...}` 是 compose 的 shell 风格展开:密码非空 → 加 `--requirepass`,密码为空 → 什么都不加 |
| `REDIS_PASSWORD` | `${REDIS_PASSWORD:-}` | 密码本体,由 `.env` 提供（见第 5 节） |
| 8001 端口 | `127.0.0.1:8001:8001` | RedisInsight 控制台**没有登录认证**,只绑回环口 |

**坑**

- 🔴 **密码不能含空格和通配符**:`REDIS_ARGS` 在入口脚本里是**不带引号**展开的,按空格切分,含空格会被拆成两个参数。
- 🔴 **这台 Redis 是多个项目共用的**:开密码前先确认别的项目怎么连的,免得把人家的应用打成 `NOAUTH`。
- 密码为空时应用侧也不发 AUTH —— **两边读同一个 `.env`,天然一致**,不用改两处。
- 别的机器要开 RedisInsight 走 SSH 端口转发:`ssh -L 8001:127.0.0.1:8001 root@192.168.100.101`。

**端口与数据**:6379、8001（仅回环）；`redis-stack/data`。

---

### <a id="sec-4-3"></a>4.3 PostgreSQL + pgvector

**用途**:主存储。7 个服务（网关不连库）连 4 个库 —— **不是 `robot`**（那是遗留默认库）:

| 库 | 谁用 |
|---|---|
| `pg_chat` | chat / memory / auth |
| `pg_catalog` | catalog / media |
| `pg_knowledge` | knowledge |
| `pg_retrieval` | retrieval（里面还有向量表 `t_vector_store`） |

4 个库由一次性容器 `pg-init` 建（见第 10 节）。

| 配置项 | 取值 | 为什么 |
|---|---|---|
| `POSTGRES_PASSWORD` | `${POSTGRES_PASSWORD:-postgres}` | **应用侧读同一个 `.env` 的同名变量**（见 `deploy/docker-compose.services.yml`）,两边必须一致。改密码 → 改 `.env` → 两边一起重建 |
| `POSTGRES_DB` | `robot` | 遗留默认库,业务库不靠它 |
| `POSTGRES_USER` | `postgres` | pgvector 扩展要这个账号有 `CREATE EXTENSION` 权限 |

**坑**

- pgvector 扩展由 Spring AI 的 `PgVectorStore` 自动建（`initialize-schema: true`）,要求 `postgres` 账号有 `CREATE EXTENSION` 权限 —— 建向量列前先确认扩展在位。
- `pg-init` 必须用 `-h pgvector` **走网络**:那是**另一个容器**,unix socket 不共享。

**端口与数据**:5432；`pgvector/data`。

---

### <a id="sec-4-4"></a>4.4 Elasticsearch + IK 分词

**用途**:`smartqa-retrieval` 的关键词召回那一路,索引 `rag_chunk`。

🔴 **必须装 IK 插件**:建索引用 `ik_max_word`、查询用 `ik_smart`（见 `EsChunkServiceImpl`）。
没装的话建索引直接失败 —— `analyzer [ik_max_word] not found`。改成 `standard` 也能跑,
但它把中文按单字切,召回质量差一截,**别当成平替**。

| 配置项 | 取值 | 为什么 |
|---|---|---|
| `xpack.security.enabled` | `false` | 应用侧 `spring.elasticsearch.uris` 只有地址、不带凭据,所以必须关掉 xpack 安全 |
| `discovery.type` | `single-node` | 单节点 |
| `ES_JAVA_OPTS` | `-Xms512m -Xmx512m` | 堆固定 512M |

**坑**

- 🔴 **插件版本必须与 ES 版本一致**（9.4.2 ↔ `analysis-ik/9.4.2`）,错版本起不来。
- 🔴 **数据目录属主必须是 `1000:0`**（容器以 uid 1000 运行）,否则节点启动拿不到 `node.lock` 而反复重启,9200 端口无人监听。
- **词典文件必须一起装**:`elasticsearch-plugin install` 只写 jar,词典缺了分词器报 `Main Dict not found`,调用 `_analyze` 返回 500。`es-plugin-init` 是把 jar + `config/` 整目录一起拷进去的。
- `es-index-init` 预建索引时,**索引已存在就不重建** —— 重建会丢已入库的块。

**端口与数据**:9200；`elasticsearch/data`、`elasticsearch/plugins`。

---

### <a id="sec-4-5"></a>4.5 RocketMQ

**用途**:知识入库的异步通道。`smartqa-knowledge`（api 角色）上传文件后发消息
（`smartqa-knowledge-md-ready` / `md-ready`）,`smartqa-knowledge-worker` 消费并向量化。
`autoCreateTopicEnable=true`,Topic 首次发送时自动创建,不用手工建。

| 配置项 | 取值 | 为什么 |
|---|---|---|
| `NAMESRV_ADDR` | `rmqnamesrv:9876` | 同一张网络内用服务名互访 |
| `broker.conf` 的 `brokerIP1` | `192.168.100.101` | **必须是客户端可达的地址** —— NameServer 会把它下发给客户端,写成容器名或 172 网段地址时客户端连不上。虚拟机 IP 变了这里要跟着改 |
| `broker.conf` 的 `brokerRole` | `ASYNC_MASTER` | 单机异步主 |
| `broker.conf` 的 `flushDiskType` | `ASYNC_FLUSH` | 异步刷盘 |

**坑**

- 🔴 **容器以 uid 3000 运行**,宿主机上的 `store` 与日志目录属主必须是 `3000:3000`,否则 broker 启动写目录失败,报 `failed to obtain node locks` 一类的权限异常。
- `broker.conf` 是**容器外文件**,文件不存在时 Docker 会建个同名目录,broker 就起不来。
- 健康检查里也写了 `192.168.100.101` —— 换机器时和 `brokerIP1` 一起改。

**端口与数据**:9876（NameServer）、10909 / 10911 / 10912（Broker）;`rocketmq/store`、`rocketmq/broker-logs`、`rocketmq/namesrv-logs`。

---

### <a id="sec-4-6"></a>4.6 Nacos

**用途**:8 个服务全部注册到 Nacos,网关按服务名 `lb://smartqa-xxx` 找实例。

⚠️ **本项目只用注册发现,不用配置中心** —— `application.yml` 里只有 `spring.cloud.nacos.discovery`,
没有 `config`。所以配置全部走本地文件 + 环境变量,改配置不用动 Nacos。

| 配置项 | 取值 | 为什么 |
|---|---|---|
| `PREFER_HOST_MODE` | `ip` | **不是 `hostname`**:hostname 模式下 Nacos 把自己的**容器 hostname**（容器 ID）报给客户端,客户端要能解析它才连得上 9848;ip 模式报的是容器内网 IP,同网络的容器直连即可 |
| `NACOS_AUTH_ENABLE` | `false` | 本项目不带 Nacos 账号 |
| `MODE` | `standalone` | 单机模式,用内置 Derby,不额外装 MySQL |
| 命名空间 | `smartqa` / group `SMARTQA_GROUP` | 由 `nacos-init` 自动创建 |

**坑**

- 🔴 **9848 端口必须开** —— 2.x 的 gRPC 客户端端口,不开的话客户端注册失败(看着像 Nacos 挂了,其实是端口没通)。
- **命名空间 ID 必须是 `smartqa`**（不是显示名）—— 与 8 个服务的 `NACOS_NAMESPACE` 对齐。group 是动态的,不用预建。
- 网关的 `/v1/auth/**` → `lb://smartqa-auth`:**`smartqa-auth` 没起时登录请求是 503（lb 找不到实例）不是 401**。

**端口与数据**:8848、9848、9849；命名卷 `nacos-data`、`nacos-logs`。

---

### <a id="sec-4-7"></a>4.7 SearXNG

**用途**:联网搜索的**降级出口**。

⚠️ **现状**:本项目的联网搜索走 **MiniMax 服务端的 `web_search` 工具**
（`application-common.yml` → `app.models.minimax.web-search`）,**代码目前不调 SearXNG**。
保留它是为了**降级**:MiniMax 侧不可用（欠费/限流/区域策略）时,还有一条自建的搜索出口可以切过去,
不用临时现搭。接线方式见 [`deploy/README.md`](../../deploy/README.md) §5.2。

`settings.yml` 由一次性容器 `searxng-init` 生成,里面有几处是**按实测结果**定下来的:

| 配置项 | 取值 | 依据 |
|---|---|---|
| `outgoing.request_timeout` | `10.0` | 官方默认 3 秒,而实测可达站点的响应时间为 1.7～4.8 秒,超时过短会让引擎在拿到响应前被掐断 |
| 启用引擎 | 21 个 | 响应时间在 2 秒内、且覆盖各分类的引擎（依据首选项页「引擎响应时间」排行） |
| 禁用的引擎 | 官方默认启用的 106 个 | 这些引擎在当前网络全部不可达,每次失败都消耗查询预算、还让结果容器提前关闭 |
| `base_url` | `https://cn.bing.com` | Bing 的默认域名 `www.bing.com` 在当前网络不可达 |

**坑**

- 引擎目录不受限制,首选项页仍显示官方全部 341 个引擎,勾选状态存在浏览器 Cookie 里。
- 首选项页的**分类选项**由已启用引擎的所属分类决定 —— 每个分类至少要有一个可用引擎,分类页签才会出现。
- 容器内域名解析走守护进程 `daemon.json` 的 `dns` 列表,保留多个解析器可互相兜底:只留一个时连续查询会触发对端限流,解析间歇性失败导致引擎全部超时。
- 容器以 uid 977 运行,`searxng-init` 生成完配置要 `chown` 成它可读。

**端口与数据**:8888 → 容器 8080；`searxng/config`、`searxng/data`。

---

### <a id="sec-4-8"></a>4.8 Zipkin

**用途**:链路追踪。8 个服务的 `management.tracing.sampling.probability` 由环境变量
`TRACING_SAMPLING_PROBABILITY` 决定（默认 `1.0` 全采样）。排障时在控制台按 `requestId`
串起一次请求经过的各个服务。

生产建议把采样率降到 `0.1`。采样率在**微服务编排**里注入,不在中间件编排里 —— 见
[`deploy/docker-compose.services.yml`](../../deploy/docker-compose.services.yml)。

**端口与数据**:9411；无持久化。

---

### <a id="sec-4-9"></a>4.9 Prometheus 与 Grafana

**用途**:指标采集与仪表盘。代码只暴露了 `/actuator/prometheus` 端点,采不采是运维的事。

⚠️ **这两个归在 `observability` profile 里,默认 `docker compose up -d` 不会起它们**,
要用得显式带上:

```bash
sudo docker compose --env-file .env --profile observability up -d
```

采集目标与数据源**都写服务名而不是 IP** —— 8 个微服务容器和 Prometheus 在同一张网络
（`docker-services_services-network`）上,用服务名最稳,换机器、改 IP 都不用动这两个文件。
（`knowledge-worker` 没发布到宿主机但容器名可用,要采它得先给编排里那个服务加一段 `ports`。）

**端口与数据**:9090、3000；命名卷 `prom-data`、`grafana-data`。
配置文件在 [`deploy/conf/prometheus/prometheus.yml`](../../deploy/conf/prometheus/prometheus.yml)
与 [`deploy/conf/grafana/provisioning/datasources/datasources.yml`](../../deploy/conf/grafana/provisioning/datasources/datasources.yml)。

---

### <a id="sec-4-10"></a>4.10 Nginx

**用途**:边缘入口 —— 前端构建产物（dist）当静态站点发出去,接口请求转给网关。

| 配置项 | 取值 | 为什么 |
|---|---|---|
| 上游 | `192.168.100.101:8080` | **是 8080,不是 8081** —— 全量编排里那份 `nginx.conf` 指向的是别的项目（上游 8081、location 正则里也没有本项目的路径）,照抄会 404 |
| `proxy_buffering off` | 关 | 🔴 **SSE 必须关缓冲**:AI 长回答是流式吐字,nginx 一缓冲前端就看着像页面卡死 |
| `proxy_read_timeout` | `3600s` | 网关自己读超时 300s、应用侧 SSE 总时限也是 300s,**一次回答的硬上限是 300 秒**;这里给 3600s 只是不让 nginx 成为更短的那一环 |

配置文件在 [`deploy/conf/nginx/nginx.conf`](../../deploy/conf/nginx/nginx.conf)。
`nginx/html` 目录放前端构建产物,目录为空不影响启动,访问首页时才 404。

**端口与数据**:80、443；`nginx/html`、`nginx/certs`。

---

### <a id="sec-4-11"></a>4.11 跨服务约定

这几条在编排里处处生效,改配置时别踩:

| 约定 | 说明 |
|---|---|
| **网络名固定** | `services-network` 的名字显式写成 `docker-services_services-network` —— 微服务编排以 `external` 方式引用它,名字对不上微服务之间就互相看不见 |
| **两种 `depends_on` 条件** | `service_healthy` = 等对方健康（常驻服务）;`service_completed_successfully` = 等对方**跑完退出**（一次性初始化容器用这个） |
| **`profiles`** | `observability` profile 里的服务默认不启动 |
| **`restart: "no"`** | 一次性任务容器跑完就退,不自动重启 |
| **编排里的 shell 变量写 `$$`** | Compose 在容器启动前就做插值,单个 `$` 会被替换成空串（第 3 节有判据） |
| **数据目录沿用原相对路径** | `cassandra/data`、`redis-stack/data`、`pgvector/data`、`elasticsearch/data`、`rocketmq/*` —— 重建容器不碰目录里的东西 |
| **覆盖不会删掉别的容器** | Compose 只管编排文件里有的服务;全量栈里的 WeKnora / Loki / Alloy 不在这份编排里,覆盖之后仍在跑 |

---

## <a id="sec-5"></a>5. .env（密钥唯一来源）

密码等敏感值一律从 `/opt/docker-services/.env` 读,编排文件里只写 `${变量名}`。

```bash
cat > /opt/docker-services/.env <<'EOF'
CASSANDRA_CLUSTER_NAME=cassandra-cluster

# PostgreSQL 密码:中间件与应用侧读的是同一个变量,别分两处改
POSTGRES_PASSWORD=REPLACE_WITH_YOUR_PASSWORD

# Redis 密码:留空 = 不设密码(应用侧也不发 AUTH,两边一致);
# 填上 = Redis 加 requirepass,应用侧自动带上 AUTH。
# ⚠️ 密码不能含空格和通配符(REDIS_ARGS 按空格切分)
# ⚠️ 这台 Redis 是多个项目共用的,开密码前先确认别的项目怎么连的
REDIS_PASSWORD=

# Grafana 管理员密码(只在 observability profile 启动时用)
GRAFANA_ADMIN_PASSWORD=REPLACE_WITH_YOUR_PASSWORD
EOF
chmod 600 /opt/docker-services/.env
```

`REDIS_PASSWORD` 为空时编排里的 `${REDIS_PASSWORD:+ --requirepass ...}` 展开为空串,Redis 与应用侧都不发 AUTH。
`.env` 文件**整个不存在**时 compose 会告警 `The "REDIS_PASSWORD" variable is not set`,建好文件就没了。

> ⚠️ **JWT 密钥不在这里** —— 它属于微服务（`smartqa-auth`）,注入方式见 [`deploy/README.md`](../../deploy/README.md) §3.5。

---

## <a id="sec-6"></a>6. 启动

```bash
cd /opt/docker-services
sudo docker compose --env-file .env config    # 先校验，比启动后再翻日志快
sudo docker compose --env-file .env up -d
sudo docker compose --env-file .env ps
```

Prometheus 与 Grafana 归在 `observability` profile 里,默认**不会**启动:

```bash
sudo docker compose --env-file .env --profile observability up -d
```

Compose 会按 `depends_on` 声明的依赖顺序启动:5 个一次性初始化容器先跑完退出,依赖它们的服务才接着拉起。

从本机操作虚拟机(**本机不需要装 Docker**):

```bash
bash tools/vm-compose.sh up
bash tools/vm-compose.sh ps
bash tools/vm-compose.sh doctor        # 一键体检
```

---

## <a id="sec-7"></a>7. 验证

### <a id="sec-7-1"></a>7.1 Cassandra

```bash
sudo docker compose exec cassandra nodetool status
sudo docker compose exec cassandra cqlsh -e "SELECT cluster_name, data_center, rack FROM system.local;"
```

`nodetool status` 里状态为 `UN` 表示节点正常并已分配令牌。

### <a id="sec-7-2"></a>7.2 Redis

```bash
sudo docker compose exec redis-stack redis-cli ping
sudo docker compose exec redis-stack redis-cli module list
```

开了密码就用 `redis-cli -a "$REDIS_PASSWORD" ping`。

### <a id="sec-7-3"></a>7.3 SearXNG

```bash
curl -s -o /dev/null -w 'healthz %{http_code}
' http://127.0.0.1:8888/healthz
curl -s "http://127.0.0.1:8888/search?q=cassandra&format=json" | head -c 300
```

返回结果里包含 `query`、`results`、`unresponsive_engines` 等字段。`unresponsive_engines`
列出的是当前网络下不可达的搜索引擎。

### <a id="sec-7-4"></a>7.4 PostgreSQL

```bash
sudo docker compose exec pgvector psql -U postgres -d robot -c "SELECT version();"
sudo docker compose exec pgvector psql -U postgres -d robot -c "CREATE EXTENSION IF NOT EXISTS vector; SELECT extversion FROM pg_extension WHERE extname = 'vector';"
```

4 个业务库由 `pg-init` 建好后在这里能查到:

```bash
sudo docker compose exec pgvector psql -U postgres -d postgres -c "\l"
```

### <a id="sec-7-5"></a>7.5 Elasticsearch

```bash
curl -s "http://127.0.0.1:9200/_cluster/health?pretty"
curl -s "http://127.0.0.1:9200/_cat/plugins?v"
curl -s "http://127.0.0.1:9200/_cat/indices?v"
```

`_cat/plugins` 里出现 `analysis-ik` 及版本号表示中文分词插件已加载。分词效果用 `_analyze` 确认:

```bash
curl -s -X POST "http://127.0.0.1:9200/_analyze" -H "Content-Type: application/json" -d '{"analyzer":"ik_smart","text":"小哈星球的项目实战专栏用了 Redisson 分布式锁"}'
```

`ik_smart` 输出较粗的词,`ik_max_word` 会额外切出「分布」「式」等更细的候选词。

### <a id="sec-7-6"></a>7.6 RocketMQ 与 Nacos

```bash
sudo docker compose exec rmqbroker sh /home/rocketmq/rocketmq-5.3.2/bin/mqadmin brokerStatus -n rmqnamesrv:9876 -b 192.168.100.101:10911 | head -20
curl -s "http://127.0.0.1:8848/nacos/v1/console/namespaces"
```

### <a id="sec-7-7"></a>7.7 一次性初始化容器

```bash
for c in pg-init es-plugin-init es-index-init nacos-init searxng-init; do
  printf '%-16s %s
' "$c" "$(docker inspect -f '{{.State.ExitCode}}' "$c")"
done
```

全是 `0` 才算没问题。逐个确认它们确实把活干完了,见第 10 节。

### <a id="sec-7-8"></a>7.8 可观测性组件

```bash
curl -s -o /dev/null -w 'prometheus %{http_code}
' http://127.0.0.1:9090/-/healthy
curl -s -o /dev/null -w 'grafana %{http_code}
' http://127.0.0.1:3000/api/health
curl -s -o /dev/null -w 'zipkin %{http_code}
' http://127.0.0.1:9411/health
curl -s -o /dev/null -w 'nginx %{http_code}
' http://127.0.0.1/nginx-health
```

四个接口都返回 200 表示指标采集、链路追踪与边缘入口均可用,Grafana 控制台在 `http://192.168.100.101:3000`。

### <a id="sec-7-9"></a>7.9 资源占用

```bash
sudo docker stats --no-stream
```

Cassandra 的内存开销由五部分构成,容器总占用并不等于堆大小:

| 组成 | 取值 | 说明 |
|------|------|------|
| Java 堆 | 1G | 由 `MAX_HEAP_SIZE` 决定,存放 Memtable 与对象 |
| 堆外直接内存 | 256M | 由 `MAX_DIRECT_MEMORY_SIZE` 决定 |
| JVM 元空间与代码缓存 | 约 250M | 类元数据与即时编译代码 |
| 线程栈与本地内存 | 约 200M | Cassandra 线程数量较多 |
| 键缓存与计数器缓存 | 51 MiB 与 25 MiB | 5.0 的自动取值 |

---

## <a id="sec-8"></a>8. 常用命令速查

下列命令在 `/opt/docker-services/` 目录下执行;用 `tools/vm-compose.sh` 时在本机执行即可(自动走 SSH)。

| 目的 | 命令 |
|------|------|
| 启动 | `sudo docker compose --env-file .env up -d` |
| 启动（含可观测性） | `sudo docker compose --env-file .env --profile observability up -d` |
| 停止 | `sudo docker compose stop` |
| 重启 | `sudo docker compose restart cassandra` |
| 状态 | `sudo docker compose ps` |
| 实时日志 | `sudo docker compose logs -f cassandra` |
| 进入容器 | `sudo docker compose exec cassandra bash` |
| 交互式 CQL | `sudo docker compose exec cassandra cqlsh` |
| Redis 客户端 | `sudo docker compose exec redis-stack redis-cli` |
| SearXNG JSON 搜索 | `curl "http://127.0.0.1:8888/search?q=关键词&format=json"` |
| PostgreSQL 客户端 | `sudo docker compose exec pgvector psql -U postgres -d robot` |
| 业务库清单 | `sudo docker compose exec pgvector psql -U postgres -d postgres -c "\l"` |
| RocketMQ 集群状态 | `sudo docker compose exec rmqbroker sh /home/rocketmq/rocketmq-5.3.2/bin/mqadmin brokerStatus -n rmqnamesrv:9876 -b 192.168.100.101:10911` |
| Elasticsearch 插件 | `curl -s http://127.0.0.1:9200/_cat/plugins?v` |
| 索引清单 | `curl -s http://127.0.0.1:9200/_cat/indices?v` |
| Nacos 命名空间 | `curl -s http://127.0.0.1:8848/nacos/v1/console/namespaces` |
| 节点状态 | `sudo docker compose exec cassandra nodetool status` |
| 生效配置 | `sudo docker compose --env-file .env config` |
| 重建单个服务 | `sudo docker compose up -d --force-recreate cassandra` |
| 单独重跑初始化容器 | `sudo docker compose up es-plugin-init` |
| 初始化容器退出码 | `docker inspect -f '{{.State.ExitCode}}' es-plugin-init` |
| 停止并删除容器 | `sudo docker compose down` |
| 内存占用 | `sudo docker stats --no-stream` |
| 查看全部容器 | `docker ps -a` |
| 磁盘占用统计 | `docker system df` |
| 清理悬空镜像与已停止容器 | `docker system prune` |

---

## <a id="sec-9"></a>9. 服务访问信息

| 服务 | 容器内地址 | 服务器本机 | 外部客户端 |
|------|-----------|------------|------------|
| Cassandra | `cassandra:9042` | `127.0.0.1:9042` | `192.168.100.101:9042` |
| Redis Stack | `redis-stack:6379` | `127.0.0.1:6379` | `192.168.100.101:6379` |
| RedisInsight | `redis-stack:8001` | `127.0.0.1:8001` | **不开放**,走 SSH 端口转发 |
| SearXNG | `searxng:8080` | `127.0.0.1:8888` | `192.168.100.101:8888` |
| PostgreSQL | `pgvector:5432` | `127.0.0.1:5432` | `192.168.100.101:5432` |
| RocketMQ NameServer | `rmqnamesrv:9876` | `127.0.0.1:9876` | `192.168.100.101:9876` |
| RocketMQ Broker | `rmqbroker:10911` | `127.0.0.1:10911` | `192.168.100.101:10911` |
| Nacos 控制台 | `nacos:8848` | `127.0.0.1:8848` | `192.168.100.101:8848` |
| Zipkin | `zipkin:9411` | `127.0.0.1:9411` | `192.168.100.101:9411` |
| Prometheus | `prometheus:9090` | `127.0.0.1:9090` | `192.168.100.101:9090` |
| Grafana | `grafana:3000` | `127.0.0.1:3000` | `192.168.100.101:3000` |
| Nginx 入口 | `nginx:80` | `127.0.0.1:80` | `192.168.100.101:80` |
| Elasticsearch | `elasticsearch:9200` | `127.0.0.1:9200` | `192.168.100.101:9200` |

---

## <a id="sec-10"></a>10. 一次性初始化容器

本编排里有 5 个跑完就退的容器,它们不是常驻服务,`docker compose ps` 里看到 `Exited (0)` 是**正常状态**:

| 容器 | 做什么 | 幂等判据 |
|------|--------|----------|
| `pg-init` | 建 4 个业务库 `pg_chat` / `pg_catalog` / `pg_knowledge` / `pg_retrieval` | 库已存在就跳过 |
| `es-plugin-init` | 下载并安装 IK 分词插件与词典 | 插件目录已存在就跳过 |
| `es-index-init` | 预建 `rag_chunk` 索引（映射与 `EsChunkServiceImpl#ensureIndex` 一致） | 索引已存在就跳过,**不重建**——重建会丢已入库的块 |
| `nacos-init` | 建命名空间 `smartqa` | Nacos 已存在时返回「namespace already exist」,不算失败 |
| `searxng-init` | 生成 SearXNG 的 `settings.yml` 与随机 `secret_key` | 配置文件已存在就跳过 |

**`Exited (0)` 是成功,不是失败** —— 它们跑完就退,退出码 0 表示活干完了。真正的失败长相是
`Exited (1)` 或任何非 0 退出码,用 `docker compose logs <服务名>` 看具体报错。

> 🔴 **`es-plugin-init` 第二次跑是空操作**:脚本里的 `if [ ! -d .../analysis-ik ]` 守卫命中,
> **一条命令都不执行、日志为空、几毫秒就退出**。看到 `docker start es-plugin-init` 之后容器立刻
> `Exited (0)`、日志一行没有,那是幂等表现,不是故障。判定插件是否就绪看 `_cat/plugins` 与 `_analyze`,
> 不要看容器状态。

这些容器都被别的服务用 `depends_on` 的 `service_completed_successfully` 等着,所以
`docker compose up -d` 会自动按顺序跑完它们再拉起依赖方。想单独重跑某一个:

```bash
sudo docker compose up es-plugin-init      # 重新拉起并执行
sudo docker compose logs es-plugin-init     # 看它到底干了什么
```
