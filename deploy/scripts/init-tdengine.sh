#!/usr/bin/env bash
# 初始化 TDengine 数据库与超级表（任务 T03，domain-model 第 10 节）
#
# 可重复执行：每次都完整执行 init-tdengine.sql，SQL 中全部使用 IF NOT EXISTS。
# 前置条件：docker compose -f deploy/compose/docker-compose.dev.yml up -d 已启动 tdengine。
#
# 说明：降采样超级表在此创建；流计算（WATERMARK 5m 等）由 T05 提供，不在本任务范围。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

COMPOSE_FILE="deploy/compose/docker-compose.dev.yml"
SQL_FILE="deploy/tdengine/init-tdengine.sql"
STREAM_FILE="deploy/tdengine/streams.sql"

for file in "$SQL_FILE" "$STREAM_FILE"; do
  if [ ! -f "$file" ]; then
    echo "未找到 $file" >&2
    exit 1
  fi
done

echo "等待 tdengine 就绪…"
ready=0
for _ in $(seq 1 30); do
  if docker compose -f "$COMPOSE_FILE" exec -T tdengine taos -s "show databases;" >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done

if [ "$ready" -ne 1 ]; then
  echo "tdengine 未就绪，请先启动：docker compose -f $COMPOSE_FILE up -d" >&2
  exit 1
fi

echo "执行 $SQL_FILE"
docker compose -f "$COMPOSE_FILE" exec -T tdengine taos <"$SQL_FILE"

echo "执行 $STREAM_FILE"
docker compose -f "$COMPOSE_FILE" exec -T tdengine taos <"$STREAM_FILE"

echo "校验：数据库、超级表与流"
docker compose -f "$COMPOSE_FILE" exec -T tdengine taos -s "show databases;"
docker compose -f "$COMPOSE_FILE" exec -T tdengine taos -s "show bms_raw.stables;"
docker compose -f "$COMPOSE_FILE" exec -T tdengine taos -s "show bms_agg.stables;"
docker compose -f "$COMPOSE_FILE" exec -T tdengine taos -s "show bms_agg.streams;"

echo "初始化完成（脚本可重复执行）"
