#!/bin/bash
# ============================================================================
# 一键启动全部微服务(本机开发用)
#
# 启动顺序有讲究:先起「被依赖的」,再起「依赖别人的」——
#   retrieval / memory / catalog  ← chat / knowledge 要调它们
#   chat                          ← knowledge 的 SSE 不依赖它,但网关要
#   knowledge(api) → knowledge(worker) → gateway
#
# ⚠️ 每个服务都要给「本机 IP」,Nacos 探测到的会是容器内网地址,
#    网关按那个地址回连会失败 —— 所以统一 NACOS_DISCOVERY_IP=127.0.0.1。
#
# 用法:
#   bash start-all.sh          启动全部
#   bash start-all.sh stop     全部停掉
# ============================================================================
set -u
# ⚠️ pwd -W:Git Bash 默认给的是 /f/... 这种 POSIX 路径,Java(on Windows)认不了,
#    必须转成 F:/... 这种 Windows 路径
ROOT="$(cd "$(dirname "$0")/.." && pwd -W)"
LOG_DIR="$ROOT/deploy/logs"
mkdir -p "$LOG_DIR"

# 服务名 端口 堆上限（含 smartqa-auth 8088 —— 少它登录就不可用）
SERVICES=(
  # ⚠️ smartqa-auth 必须在这里 —— 网关有 /v1/auth/** → lb://smartqa-auth,
  #    它没起时登录请求是 503(lb 找不到实例)不是 401,而且自检循环里没有 8088 会「看起来全绿」。
  #    密钥绝不写进本脚本:SMARTQA_AUTH_JWT_SECRET 由调用方从环境注入。
  "smartqa-auth 8088 256m"
  "smartqa-retrieval 8083 300m"
  "smartqa-catalog 8086 256m"
  "smartqa-memory 8085 320m"
  "smartqa-chat 8082 400m"
  "smartqa-knowledge 8084 320m"
  "smartqa-media 8089 320m"
)
export NACOS_DISCOVERY_IP="${NACOS_DISCOVERY_IP:-127.0.0.1}"

# ⚠️ **auth 的密钥由调用方注入,本脚本绝不写值**:
#   SMARTQA_AUTH_JWT_SECRET  JWT 签名密钥(HS256,≥32 字符)—— **写进脚本等于把密钥进版本库**
#
#   🔴 **全项目只配一次**:本机开发时密钥在
#      `smartqa-common/src/main/resources/application-auth-local.yml`(gitignored,不进 jar),
#      所有服务从 common 里读同一把。本脚本在没设环境变量时**运行时**从那个文件读出来注入
#      (值只出现在子进程环境变量里,不进脚本、不进命令行、不进版本库)。
#      生产/容器走环境变量 —— 此时不需要这个文件。
#
# 用法:
#   bash start-all.sh                          # 从 common 的本地文件读密钥
#   export SMARTQA_AUTH_JWT_SECRET='<从密钥管理拿>'   # 显式指定(优先级更高)
#   bash start-all.sh
#
# 🔴 2026-12-09 起鉴权**一律强制**(shadow/enforced 开关已删除,不留长期开关):
#    **密钥有「两个来源」**:① 环境变量 SMARTQA_AUTH_JWT_SECRET(优先);
#      ② application-local.yml(经 --spring.config.additional-location=file:<模块>/src/main/resources/
#         从**源码树**读,profile=local 时生效)。
#    **启动失败的真正条件是「两个来源都没有」或「密钥短于 32 字符」** —— 不是「没导出环境变量」。
#    (2026-12-10 qa 实测:不注入环境变量 auth 照样起来,因为源码树的 local yml 里有密钥;
#     jar 里没有密钥 —— 只有 application-example.yml,pom 排除生效。)
#    所以自检时 8088 必须是 ✅;其它 8 个全绿而 8088 ❌ = 登录整体不可用
#    (网关 /v1/auth/** → lb://smartqa-auth 找不到实例,返回 **503 不是 401**)。
#    回滚没有「降级成只解析不拦」这条路,只能换回上一个包。

# 密钥:环境变量优先;没有就从 common 的**唯一那份**本地文件读(运行时读,不进脚本、不进命令行)。
# ⚠️ jar 里没有这个文件(pom 把它排除在包外)→ jar 运行只能靠环境变量传进去。
if [ -z "${SMARTQA_AUTH_JWT_SECRET:-}" ]; then
  SECRET_FILE="$ROOT/smartqa-common/src/main/resources/application-auth-local.yml"
  if [ -f "$SECRET_FILE" ]; then
    SMARTQA_AUTH_JWT_SECRET="$(sed -n 's/^[[:space:]]*secret:[[:space:]]*\([^[:space:]]*\).*/\1/p' "$SECRET_FILE" | head -1)"
    export SMARTQA_AUTH_JWT_SECRET
    echo "  → 密钥来源: $SECRET_FILE"
  else
    echo "  ✗ 没有 $SECRET_FILE,且环境变量 SMARTQA_AUTH_JWT_SECRET 未设置 —— 服务会启动失败"
  fi
fi

stop_all() {
  for p in 8080 8082 8083 8084 8085 8086 8087 8088 8089; do
    pid=$(netstat -ano 2>/dev/null | grep LISTENING | grep ":$p " | head -1 | awk '{print $5}')
    [ -n "$pid" ] && taskkill //F //PID "$pid" >/dev/null 2>&1
  done
  echo "全部服务已停止"
}

if [ "${1:-}" = "stop" ]; then
  stop_all
  exit 0
fi

stop_all
sleep 2

start_one() {
  local mod="$1" port="$2" heap="$3"
  local jar="$ROOT/$mod/target/$mod-0.0.1-SNAPSHOT-exec.jar"
  if [ ! -f "$jar" ]; then
    echo "  ✗ $mod 的 jar 不存在 —— 先跑 mvn -DskipTests install"
    return 1
  fi
  nohup java -Xmx"$heap" -XX:MaxMetaspaceSize=160m \
    -jar "$jar" \
    --server.port="$port" \
    --spring.config.additional-location="file:$ROOT/$mod/src/main/resources/" \
    > "$LOG_DIR/$mod.log" 2>&1 &
  echo "  → $mod 已起(port $port,日志 $LOG_DIR/$mod.log)"
}

echo "启动微服务..."
for s in "${SERVICES[@]}"; do
  start_one $s
  sleep 8
done

# worker 角色:同一个 jar 换主类
echo "  → 启动 knowledge-worker(消费 RocketMQ 消息)"
nohup java -Xmx320m -XX:MaxMetaspaceSize=160m \
  "-Dloader.main=com.smartqa.knowledge.KnowledgeWorkerApplication" \
  -cp "$ROOT/smartqa-knowledge/target/smartqa-knowledge-0.0.1-SNAPSHOT-exec.jar" \
  org.springframework.boot.loader.launch.JarLauncher \
  --spring.config.additional-location="file:$ROOT/smartqa-knowledge/src/main/resources/" \
  --spring.application.name=smartqa-knowledge-worker \
  --app.knowledge.role=worker \
  --server.port=8087 \
  > "$LOG_DIR/knowledge-worker.log" 2>&1 &
sleep 8

echo "  → 启动 api-gateway"
nohup java -Xmx256m -XX:MaxMetaspaceSize=160m \
  -jar "$ROOT/smartqa-gateway/target/smartqa-gateway-0.0.1-SNAPSHOT-exec.jar" \
  --server.port=8080 \
  --spring.config.additional-location="file:$ROOT/smartqa-gateway/src/main/resources/" \
  > "$LOG_DIR/smartqa-gateway.log" 2>&1 &

echo
echo "等 30 秒后自检..."
sleep 30
for p in 8080 8082 8083 8084 8085 8086 8087 8088 8089; do
  n=$(netstat -ano 2>/dev/null | grep LISTENING | grep -c ":$p ")
  printf "  端口 %s: %s\n" "$p" "$([ "$n" -gt 0 ] && echo ✅ || echo ❌)"
done
echo
echo "网关入口: http://127.0.0.1:8080"
