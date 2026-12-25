#!/usr/bin/env bash
# PostgreSQL 备份（T71）
#
# 用法：
#   bash deploy/scripts/backup-postgres.sh --edition lite
#   bash deploy/scripts/backup-postgres.sh --edition standard
#
# 产物：$BMS_HOME/backups/postgres/bms-YYYYmmdd-HHMMSS.dump（pg_dump 自定义格式）
# 保留：BACKUP_RETENTION_DAYS（默认 14 天）
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

EDITION="${BMS_EDITION:-lite}"
ENV_FILE="${ENV_FILE:-deploy/compose/.env}"

while [ $# -gt 0 ]; do
  case "$1" in
    --edition) EDITION="$2"; shift 2 ;;
    --env-file) ENV_FILE="$2"; shift 2 ;;
    -h | --help) sed -n '2,12p' "$0"; exit 0 ;;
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
BACKUP_DIR="$BMS_HOME/backups/postgres"
RETENTION="${BACKUP_RETENTION_DAYS:-14}"
mkdir -p "$BACKUP_DIR"

compose() {
  docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

stamp="$(date +%Y%m%d-%H%M%S)"
file="$BACKUP_DIR/bms-$stamp.dump"

echo "备份 PostgreSQL 到 $file …"
compose exec -T postgres pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc >"$file"

if [ ! -s "$file" ]; then
  echo "备份文件为空，备份失败" >&2
  rm -f "$file"
  exit 1
fi

echo "校验备份可读性 …"
compose exec -T postgres pg_restore --list <"$file" >/dev/null
chmod 600 "$file"

echo "保留最近 $RETENTION 天，清理更早的备份 …"
find "$BACKUP_DIR" -name 'bms-*.dump' -type f -mtime +"$RETENTION" -print -delete || true

echo "完成：$(du -h "$file" | cut -f1)  $file"
