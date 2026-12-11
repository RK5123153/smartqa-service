# 使用方法

> 怎么把项目跑起来、怎么调接口、卡住了怎么办。

| 文档 | 内容 |
|---|---|
| [`getting-started.md`](getting-started.md) | 环境要求、密钥怎么配、打包、建库、起服务 |
| [`calling-api.md`](calling-api.md) | 怎么调接口（登录 / SSE / 在线文档 / 工具开关） |
| [`troubleshooting.md`](troubleshooting.md) | 常见问题速查 |
| [`container-middleware.md`](container-middleware.md) | 中间件容器编排：逐服务说明、每个配置项为什么这么设、启动与验证 |

## 30 秒版

```bash
# 1. 密钥
#    鉴权密钥 → 写进 smartqa-common/src/main/resources/application-auth-local.yml（全项目只这一份）
#    模型密钥 → 环境变量
export DASHSCOPE_EMBEDDING_API_KEY='<百炼的 key>'

# 2. 打包 + 建库 + 起服务
mvn -DskipTests install
#    建库：DDL 手工执行，见 deploy/db/README.md
bash deploy/start-all.sh
```

网关入口：**http://127.0.0.1:8080**（带不带 `/api` 前缀都能通）。

## 两种跑法

| 跑法 | 什么时候 | 文档 |
|---|---|---|
| **本机 JVM**（`start-all.sh`） | 改代码、跑测试 | [`getting-started.md`](getting-started.md) |
| **虚拟机 Docker** | 部署、演示、多人共用 | [`../../deploy/README.md`](../../deploy/README.md) |

中间件两种跑法都一样 —— 都可以用 Docker 起，编排见 [`../../deploy/README.md`](../../deploy/README.md)。
