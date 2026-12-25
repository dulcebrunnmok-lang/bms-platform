#!/usr/bin/env bash
# PostgreSQL 恢复（T71）
#
# 用法：
#   bash deploy/scripts/restore-postgres.sh --file /opt/bms/backups/postgres/bms-20260101-020000.dump --yes
#
# 注意：会删除并重建当前数据库，执行前请确认已停止业务写入；脚本会先自动做一次当前库备份。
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

if [ -z "$BACKUP_FILE" ]; then
  echo "必须用 --file 指定备份文件" >&2
  exit 2
fi
if [ ! -f "$BACKUP_FILE" ]; then
  echo "备份文件不存在：$BACKUP_FILE" >&2
  exit 2
fi
if [ "$CONFIRM" -ne 1 ]; then
  echo "将清空并恢复数据库 $POSTGRES_DB，确认请加 --yes" >&2
  exit 2
fi

COMPOSE_FILE="deploy/compose/docker-compose.${EDITION}.yml"
set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

compose() {
  docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

echo "停止应用服务（保留数据库运行）…"
for service in platform platform-a platform-b ingest ingest-a ingest-b web analytics-service; do
  compose stop "$service" >/dev/null 2>&1 || true
done

echo "恢复前先备份当前数据库 …"
bash deploy/scripts/backup-postgres.sh --edition "$EDITION" --env-file "$ENV_FILE"

echo "重建数据库 $POSTGRES_DB …"
compose exec -T postgres dropdb -U "$POSTGRES_USER" --if-exists --force "$POSTGRES_DB"
compose exec -T postgres createdb -U "$POSTGRES_USER" "$POSTGRES_DB"

echo "恢复 $BACKUP_FILE …"
compose exec -T postgres pg_restore -U "$POSTGRES_USER" -d "$POSTGRES_DB" --no-owner --clean --if-exists <"$BACKUP_FILE"

echo "启动应用服务 …"
if [ "${ANALYTICS_ENABLED:-false}" = "true" ]; then
  compose --profile ai up -d
else
  compose up -d
fi

echo "恢复完成。请检查平台健康与关键数据。"
