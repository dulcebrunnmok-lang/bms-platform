#!/usr/bin/env bash
# TDengine 备份（T71）
#
# 采用冷备：短暂停止 tdengine 容器，打包数据目录，再启动。
# 这样不依赖 taosdump 版本差异，保证数据文件一致。
#
# 用法：
#   bash deploy/scripts/backup-tdengine.sh --edition lite
#
# 产物：$BMS_HOME/backups/tdengine/tdengine-YYYYmmdd-HHMMSS.tar.gz
# 注意：备份期间采集与查询会中断，请安排在维护窗口。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

EDITION="${BMS_EDITION:-lite}"
ENV_FILE="${ENV_FILE:-deploy/compose/.env}"

while [ $# -gt 0 ]; do
  case "$1" in
    --edition) EDITION="$2"; shift 2 ;;
    --env-file) ENV_FILE="$2"; shift 2 ;;
    -h | --help) sed -n '2,14p' "$0"; exit 0 ;;
    *) echo "未知参数：$1" >&2; exit 2 ;;
  esac
done

COMPOSE_FILE="deploy/compose/docker-compose.${EDITION}.yml"
[ -f "$ENV_FILE" ] || { echo "未找到 $ENV_FILE" >&2; exit 1; }
[ -f "$COMPOSE_FILE" ] || { echo "未找到 $COMPOSE_FILE" >&2; exit 1; }

set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

: "${BMS_HOME:?缺少 BMS_HOME}"
BACKUP_DIR="$BMS_HOME/backups/tdengine"
RETENTION="${BACKUP_RETENTION_DAYS:-14}"
mkdir -p "$BACKUP_DIR"

compose() {
  docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

stamp="$(date +%Y%m%d-%H%M%S)"
file="$BACKUP_DIR/tdengine-$stamp.tar.gz"

echo "停止 TDengine（冷备）…"
compose stop tdengine

restore_start() {
  echo "启动 TDengine …"
  compose start tdengine >/dev/null || true
}
trap restore_start EXIT

echo "打包数据目录到 $file …"
tar -C "$BMS_HOME/data" -czf "$file" tdengine

if [ ! -s "$file" ]; then
  echo "备份文件为空，备份失败" >&2
  rm -f "$file"
  exit 1
fi
chmod 600 "$file"

echo "校验归档 …"
tar -tzf "$file" >/dev/null

echo "启动 TDengine …"
compose start tdengine
trap - EXIT

echo "保留最近 $RETENTION 天，清理更早的备份 …"
find "$BACKUP_DIR" -name 'tdengine-*.tar.gz' -type f -mtime +"$RETENTION" -print -delete || true

echo "完成：$(du -h "$file" | cut -f1)  $file"
