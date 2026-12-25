#!/usr/bin/env bash
# 初始化 TDengine 数据库与超级表（任务 T03；T71 支持指定 compose 文件）
#
# 可重复执行：每次都完整执行 init-tdengine.sql，SQL 中全部使用 IF NOT EXISTS。
# 前置条件：tdengine 容器已启动。
#
# 环境变量：
#   COMPOSE_FILE   默认 deploy/compose/docker-compose.dev.yml
#   ENV_FILE       可选，传给 docker compose --env-file（生产部署使用）
#   TAOS_USER      TDengine 用户，默认 root
#   TAOS_PASSWORD  TDengine 密码，默认 taosdata
#
# 示例（生产）：
#   COMPOSE_FILE=deploy/compose/docker-compose.lite.yml ENV_FILE=deploy/compose/.env \
#     TAOS_PASSWORD=xxx bash deploy/scripts/init-tdengine.sh
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

COMPOSE_FILE="${COMPOSE_FILE:-deploy/compose/docker-compose.dev.yml}"
ENV_FILE="${ENV_FILE:-}"
TAOS_USER="${TAOS_USER:-root}"
TAOS_PASSWORD="${TAOS_PASSWORD:-taosdata}"
SQL_FILE="deploy/tdengine/init-tdengine.sql"
STREAM_FILE="deploy/tdengine/streams.sql"

for file in "$SQL_FILE" "$STREAM_FILE"; do
  if [ ! -f "$file" ]; then
    echo "未找到 $file" >&2
    exit 1
  fi
done

COMPOSE=(docker compose)
if [ -n "$ENV_FILE" ]; then
  COMPOSE+=(--env-file "$ENV_FILE")
fi
COMPOSE+=(-f "$COMPOSE_FILE")

taos_exec() {
  "${COMPOSE[@]}" exec -T tdengine taos -u"$TAOS_USER" -p"$TAOS_PASSWORD" "$@"
}

echo "等待 tdengine 就绪…"
ready=0
for _ in $(seq 1 60); do
  if taos_exec -s "show databases;" >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done

if [ "$ready" -ne 1 ]; then
  echo "tdengine 未就绪，请先启动：docker compose -f $COMPOSE_FILE up -d tdengine" >&2
  exit 1
fi

echo "执行 $SQL_FILE"
taos_exec <"$SQL_FILE"

echo "执行 $STREAM_FILE"
taos_exec <"$STREAM_FILE"

echo "校验：数据库、超级表与流"
taos_exec -s "show databases;"
taos_exec -s "show bms_raw.stables;"
taos_exec -s "show bms_agg.stables;"
taos_exec -s "show bms_agg.streams;"

echo "初始化完成（脚本可重复执行）"
