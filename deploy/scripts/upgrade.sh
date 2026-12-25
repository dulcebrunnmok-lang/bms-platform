#!/usr/bin/env bash
# 升级部署（T71）
#
# 流程：备份 → 更新版本号 → 构建/拉取镜像 → 滚动重启 → 健康检查
# 数据库迁移由平台启动时的 Flyway 自动执行；失败时可使用备份恢复。
#
# 用法：
#   sudo bash deploy/scripts/upgrade.sh --edition lite --version 1.0.1
#   sudo bash deploy/scripts/upgrade.sh --edition standard --version 1.0.1 --no-build
#   sudo bash deploy/scripts/upgrade.sh --edition lite --skip-backup   # 不推荐
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

EDITION="${BMS_EDITION:-lite}"
ENV_FILE="${ENV_FILE:-deploy/compose/.env}"
VERSION=""
BUILD=1
BACKUP=1

while [ $# -gt 0 ]; do
  case "$1" in
    --edition) EDITION="$2"; shift 2 ;;
    --env-file) ENV_FILE="$2"; shift 2 ;;
    --version) VERSION="$2"; shift 2 ;;
    --no-build) BUILD=0; shift ;;
    --skip-backup) BACKUP=0; shift ;;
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

compose() {
  docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

OLD_VERSION="${BMS_VERSION:-unknown}"

if [ "$BACKUP" -eq 1 ]; then
  echo "升级前备份 PostgreSQL …"
  bash deploy/scripts/backup-postgres.sh --edition "$EDITION" --env-file "$ENV_FILE"
  echo "升级前备份 TDengine（冷备，会短暂中断采集）…"
  bash deploy/scripts/backup-tdengine.sh --edition "$EDITION" --env-file "$ENV_FILE"
fi

if [ -n "$VERSION" ]; then
  sed -i "s|^BMS_VERSION=.*|BMS_VERSION=${VERSION}|" "$ENV_FILE"
  echo "版本：$OLD_VERSION → $VERSION"
else
  echo "未指定 --version，沿用 BMS_VERSION=$OLD_VERSION（可能是重新构建同一版本）"
fi

if [ "$BUILD" -eq 1 ]; then
  echo "构建镜像 …"
  compose build
else
  echo "跳过构建；请确认 bms/*:${VERSION:-$OLD_VERSION} 镜像已通过 docker load 导入"
fi

echo "重建并启动服务 …"
if [ "${ANALYTICS_ENABLED:-false}" = "true" ]; then
  compose --profile ai up -d --remove-orphans
else
  compose up -d --remove-orphans
fi

echo "等待平台核心服务健康 …"
if [ "$EDITION" = "standard" ]; then
  SERVICES=("platform-a" "platform-b")
else
  SERVICES=("platform")
fi
for service in "${SERVICES[@]}"; do
  ready=0
  for _ in $(seq 1 90); do
    if compose exec -T "$service" curl -fsS http://localhost:8080/actuator/health >/dev/null 2>&1; then
      ready=1
      break
    fi
    sleep 2
  done
  if [ "$ready" -ne 1 ]; then
    echo "服务 $service 未健康。可执行：docker compose -f $COMPOSE_FILE logs $service" >&2
    echo "如需回滚：更新镜像版本后重跑本脚本 --no-build；数据恢复见 deploy/scripts/restore-*.sh" >&2
    exit 1
  fi
done

echo "检查 Web 入口 …"
if ! curl -fsS -o /dev/null "http://localhost:${HTTP_PORT:-80}/"; then
  echo "Web 入口不可访问，请检查 web 容器与 Nginx 配置" >&2
  exit 1
fi

echo "升级完成：$OLD_VERSION → ${VERSION:-$OLD_VERSION}"
