#!/usr/bin/env bash
# TDengine 恢复（T71）
#
# 用法：
#   bash deploy/scripts/restore-tdengine.sh --file /opt/bms/backups/tdengine/tdengine-20260101-020000.tar.gz --yes
#
# 注意：会替换当前 TDengine 数据目录。脚本会先把现有目录改名保留，恢复失败时可回滚。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

EDITION="${BMS_EDITION:-lite}"
ENV_FILE="${ENV_FILE:-deploy/compose/.env}"
BACKUP_FILE=""
CONFIRM=0

while [ $# -gt 0 ]; do
  case "$1" in
    --edition) EDITION="$2"; shift 2 ;;
    --env-file) ENV_FILE="$2"; shift 2 ;;
    --file) BACKUP_FILE="$2"; shift 2 ;;
    --yes) CONFIRM=1; shift ;;
    -h | --help) sed -n '2,10p' "$0"; exit 0 ;;
    *) echo "未知参数：$1" >&2; exit 2 ;;
  esac
done

if [ -z "$BACKUP_FILE" ] || [ ! -f "$BACKUP_FILE" ]; then
  echo "备份文件不存在：${BACKUP_FILE:-（未指定）}" >&2
  exit 2
fi
if [ "$CONFIRM" -ne 1 ]; then
  echo "将替换 TDengine 数据目录，确认请加 --yes" >&2
  exit 2
fi

COMPOSE_FILE="deploy/compose/docker-compose.${EDITION}.yml"
set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

: "${BMS_HOME:?缺少 BMS_HOME}"

compose() {
  docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

echo "停止应用与 TDengine …"
for service in platform platform-a platform-b ingest ingest-a ingest-b web analytics-service tdengine; do
  compose stop "$service" >/dev/null 2>&1 || true
done

stamp="$(date +%Y%m%d-%H%M%S)"
if [ -d "$BMS_HOME/data/tdengine" ]; then
  echo "保留当前数据目录为 tdengine.bak-$stamp …"
  mv "$BMS_HOME/data/tdengine" "$BMS_HOME/data/tdengine.bak-$stamp"
fi

echo "解压 $BACKUP_FILE …"
tar -C "$BMS_HOME/data" -xzf "$BACKUP_FILE"

echo "启动 TDengine 并等待就绪 …"
compose start tdengine
ready=0
for _ in $(seq 1 60); do
  if compose exec -T tdengine taos -uroot -p"${TDENGINE_PASSWORD:-taosdata}" -s "show databases;" >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done
if [ "$ready" -ne 1 ]; then
  echo "TDengine 恢复后未就绪，可将 $BMS_HOME/data/tdengine.bak-$stamp 改回后重试" >&2
  exit 1
fi

echo "启动应用服务 …"
if [ "${ANALYTICS_ENABLED:-false}" = "true" ]; then
  compose --profile ai up -d
else
  compose up -d
fi

echo "恢复完成。确认数据无误后可删除 $BMS_HOME/data/tdengine.bak-$stamp。"
