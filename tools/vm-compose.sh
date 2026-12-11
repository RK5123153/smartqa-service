#!/bin/bash
# =============================================================================
# 远端虚拟机的中间件编排入口 —— 走 SSH,本机不需要装 Docker
#
# 中间件跑在虚拟机 192.168.100.101 上,本仓库的 deploy/ 只放**编排源文件**,
# 真正的 compose 项目在虚拟机的 /opt/docker-services。
# ⚠️ **别在 Windows 上直接 `docker compose -f deploy/compose.middleware.yml`**:
#    本机没有 Docker 引擎;就算装上,compose 会把 ./elasticsearch/plugins 这类
#    相对路径解析成 **Windows 绝对路径** 再发给远端 daemon,
#    远端会新建空目录挂过去,把虚拟机上已装好的 IK 插件遮掉。
#
# 用法:
#   bash tools/vm-compose.sh ps                 看容器状态
#   bash tools/vm-compose.sh up                 拉起(默认全部)
#   bash tools/vm-compose.sh up --profile observability
#   bash tools/vm-compose.sh down
#   bash tools/vm-compose.sh restart cassandra
#   bash tools/vm-compose.sh logs -f cassandra
#   bash tools/vm-compose.sh exec pgvector psql -U postgres -d robot
#   bash tools/vm-compose.sh config             校验编排(改完先跑这个)
#   bash tools/vm-compose.sh init-status        5 个一次性容器的退出码
#   bash tools/vm-compose.sh doctor             一键体检
#   bash tools/vm-compose.sh deploy             把 deploy/ 的编排与配置拷到 VM 并 up -d
#   bash tools/vm-compose.sh shell              交互式登录虚拟机
#
# 连接参数可用环境变量覆盖:
#   SMARTQA_VM_HOST / SMARTQA_VM_USER / SMARTQA_VM_PORT / SMARTQA_VM_DIR / SMARTQA_VM_KEY
# =============================================================================
set -euo pipefail

VM_HOST="${SMARTQA_VM_HOST:-192.168.100.101}"
VM_USER="${SMARTQA_VM_USER:-root}"
VM_PORT="${SMARTQA_VM_PORT:-22}"
VM_DIR="${SMARTQA_VM_DIR:-/opt/docker-services}"
VM_KEY="${SMARTQA_VM_KEY:-$HOME/.ssh/id_ed25519_kepler_d152f246}"

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"
# ⚠️ Git Bash 下 pwd 给的是 /f/... 这种 POSIX 路径,scp 认不出;
#    pwd -W 给的是 F:/... 这种 Windows 路径,scp 认得。
REPO_ROOT_WIN="$(cd "$SCRIPT_DIR/.." && pwd -W 2>/dev/null || true)"
[ -n "$REPO_ROOT_WIN" ] && REPO_ROOT="$REPO_ROOT_WIN"

SSH_OPTS=(-p "$VM_PORT" -o BatchMode=yes -o ConnectTimeout=10 -o StrictHostKeyChecking=accept-new)
if [ -n "$VM_KEY" ] && [ -f "$VM_KEY" ]; then
  SSH_OPTS+=(-i "$VM_KEY")
else
  echo "找不到免密私钥: $VM_KEY" >&2
  echo "换个路径: SMARTQA_VM_KEY=/path/to/key bash tools/vm-compose.sh ..." >&2
  exit 1
fi

# 5 个一次性初始化容器的退出码(0 = 成功)
# ⚠️ docker inspect 查不存在的容器时,stdout 会多吐一个换行,
#    直接塞进 printf 会把「未创建」顶到下一行 —— 先 tr 掉空白再判空。
INIT_STATUS_CMD='for c in pg-init es-plugin-init es-index-init nacos-init searxng-init; do
  code=$(docker inspect -f "{{.State.ExitCode}}" "$c" 2>/dev/null | tr -d "[:space:]")
  [ -n "$code" ] || code="未创建"
  printf "  %-16s %s\n" "$c" "$code"
done'

# scp 的端口参数是大写的 -P,和 ssh 的 -p 不一样
SCP_OPTS=(-P "$VM_PORT" -o BatchMode=yes -o ConnectTimeout=10 -o StrictHostKeyChecking=accept-new -i "$VM_KEY")

# ---------------------------------------------------------------- 基础动作 --

ssh_vm() { ssh "${SSH_OPTS[@]}" "$VM_USER@$VM_HOST" "$@"; }
ssh_vm_tty() { ssh "${SSH_OPTS[@]}" -t "$VM_USER@$VM_HOST" "$@"; }

# 有本地终端就分配伪终端(交互式命令需要),否则走纯管道
ssh_run() {
  if [ -t 0 ]; then ssh_vm_tty "$@"; else ssh_vm "$@"; fi
}

# 在项目目录里跑 compose
# ⚠️ --env-file 只在 .env 存在时才加:虚拟机上没建 .env 时,
#    写死 --env-file .env 会直接报 "couldn't find env file" —— 连 ps 都看不了。
dc() {
  ssh_vm "cd '$VM_DIR' && docker compose \$( [ -f .env ] && echo '--env-file .env' || true ) $*"
}

usage() {
  # 打印文件头那段注释当作帮助(到第一行非注释为止)
  awk 'NR>1 && /^#/ { sub(/^# ?/, ""); print; next } NR>1 { exit }' "$0"
  exit "${1:-0}"
}

[ $# -ge 1 ] || usage 1
cmd="$1"; shift

case "$cmd" in
  # ---------------------------------------------------------- 生命周期 --
  up)
    # --profile 之类的参数原样透传
    dc "up -d $*"
    ;;
  down)
    dc "down"
    ;;
  pull)
    dc "pull"
    ;;
  config)
    # 改完编排先校验:比启动后再翻日志快得多
    dc "config --quiet" && echo "编排配置合法"
    ;;
  start|stop|restart)
    dc "$cmd $*"
    ;;
  rm)
    dc "rm -f $*"
    ;;

  # ---------------------------------------------------------- 查看与日志 --
  ps)
    ssh_vm "cd '$VM_DIR' && docker compose ps -a"
    ;;
  logs)
    ssh_run "cd '$VM_DIR' && docker compose \$( [ -f .env ] && echo '--env-file .env' || true ) logs $*"
    ;;
  exec)
    if [ -t 0 ]; then
      ssh_vm_tty "cd '$VM_DIR' && docker compose exec $*"
    else
      ssh_vm "cd '$VM_DIR' && docker compose exec -T $*"
    fi
    ;;

  # ---------------------------------------------------------- 一次性容器 --
  init-status)
    echo "一次性初始化容器的退出码(0 = 成功):"
    ssh_vm "$INIT_STATUS_CMD"
    ;;

  doctor)
    echo "== 容器状态 =="
    ssh_vm "cd '$VM_DIR' && docker compose ps -a"
    echo
    echo "== 一次性容器退出码(0 = 成功)= "
    ssh_vm "$INIT_STATUS_CMD"
    echo
    echo "== 关键接口探活 =="
    ssh_vm 'for u in \
      "http://127.0.0.1:8848/nacos/v1/console/health/readiness|nacos" \
      "http://127.0.0.1:9200/_cluster/health|elasticsearch" \
      "http://127.0.0.1:8888/healthz|searxng" \
      "http://127.0.0.1:9090/-/healthy|prometheus" \
      "http://127.0.0.1:3000/api/health|grafana" \
      "http://127.0.0.1:9411/health|zipkin" \
      "http://127.0.0.1/nginx-health|nginx" ; do
      url="${u%%|*}"; name="${u##*|}"
      code=$(curl -s -o /dev/null -w "%{http_code}" -m 5 "$url" 2>/dev/null || echo 000)
      printf "  %-14s %s\n" "$name" "$code"
    done'
    echo
    echo "== IK 分词插件 =="
    ssh_vm 'curl -s -m 5 http://127.0.0.1:9200/_cat/plugins?v 2>/dev/null || echo "(取不到)"'
    ;;

  # ---------------------------------------------------------- 部署 --------
  deploy)
    echo "== 拷贝编排与配置文件到 $VM_USER@$VM_HOST:$VM_DIR =="
    ssh_vm "mkdir -p '$VM_DIR'/prometheus '$VM_DIR'/nginx/html '$VM_DIR'/nginx/certs \
                '$VM_DIR'/grafana/provisioning/datasources"
    scp "${SCP_OPTS[@]}" "$REPO_ROOT/deploy/compose.middleware.yml" \
        "$VM_USER@$VM_HOST:$VM_DIR/compose.yaml"
    scp "${SCP_OPTS[@]}" "$REPO_ROOT/deploy/conf/prometheus/prometheus.yml" \
        "$VM_USER@$VM_HOST:$VM_DIR/prometheus/prometheus.yml"
    scp "${SCP_OPTS[@]}" "$REPO_ROOT/deploy/conf/nginx/nginx.conf" \
        "$VM_USER@$VM_HOST:$VM_DIR/nginx/nginx.conf"
    scp "${SCP_OPTS[@]}" "$REPO_ROOT/deploy/conf/grafana/provisioning/datasources/datasources.yml" \
        "$VM_USER@$VM_HOST:$VM_DIR/grafana/provisioning/datasources/datasources.yml"
    echo "已拷贝。校验编排:"
    dc "config --quiet" && echo "编排配置合法"
    echo
    echo "⚠️  .env 不在版本库里,虚拟机上必须自己有一份(密码从那里读)。"
    echo "   没有就先建:  ssh $VM_USER@$VM_HOST 'cat > $VM_DIR/.env' <<< 'POSTGRES_PASSWORD=...'"
    echo "   然后再执行:  bash tools/vm-compose.sh up"
    ;;

  shell)
    ssh_vm_tty
    ;;

  -h|--help|help)
    usage 0
    ;;
  *)
    echo "未知子命令: $cmd" >&2
    usage 1
    ;;
esac
