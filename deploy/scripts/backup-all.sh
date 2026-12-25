#!/usr/bin/env bash
# 全量备份（T71）：PostgreSQL + TDengine
#
# 用法：
#   bash deploy/scripts/backup-all.sh --edition lite
#
# 建议由 cron 每日执行（TDengine 为冷备，会短暂中断采集，安排在凌晨）：
#   0 2 * * * cd /opt/bms && bash deploy/scripts/backup-all.sh --edition lite >> /opt/bms/backups/backup.log 2>&1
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

echo "===== $(date '+%Y-%m-%d %H:%M:%S') 开始全量备份（$EDITION）====="
bash deploy/scripts/backup-postgres.sh --edition "$EDITION" --env-file "$ENV_FILE"
bash deploy/scripts/backup-tdengine.sh --edition "$EDITION" --env-file "$ENV_FILE"
echo "===== $(date '+%Y-%m-%d %H:%M:%S') 备份完成 ====="
