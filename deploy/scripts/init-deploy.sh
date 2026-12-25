#!/usr/bin/env bash
# 一键部署初始化（T71）
#
# 完成：环境检查 → 生成 .env（随机密码）→ 生成证书 → 目录 → 启动依赖 →
#       初始化 TDengine → 启动平台/接入/前端 → 初始化首个项目与管理员。
#
# 用法（需 root 或 docker 权限）：
#   sudo bash deploy/scripts/init-deploy.sh --edition lite
#   sudo bash deploy/scripts/init-deploy.sh --edition standard --tls
#   sudo bash deploy/scripts/init-deploy.sh --edition lite --no-build   # 使用预构建镜像
#
# 参数：
#   --edition lite|standard  部署形态，默认 lite
#   --tls                    启用 HTTPS（生成自签证书，生产请替换为企业证书）
#   --no-build               不构建镜像（镜像已通过 docker load 导入）
#   --skip-data              不创建初始项目与管理员
#   --host <域名/IP>         证书 SAN，默认本机 hostname
#   --env-file <路径>        默认 deploy/compose/.env
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

EDITION="lite"
TLS=0
BUILD=1
SKIP_DATA=0
HOST=""
ENV_FILE="deploy/compose/.env"

while [ $# -gt 0 ]; do
  case "$1" in
    --edition) EDITION="$2"; shift 2 ;;
    --tls) TLS=1; shift ;;
    --no-build) BUILD=0; shift ;;
    --skip-data) SKIP_DATA=1; shift ;;
    --host) HOST="$2"; shift 2 ;;
    --env-file) ENV_FILE="$2"; shift 2 ;;
    -h | --help) sed -n '2,22p' "$0"; exit 0 ;;
    *) echo "未知参数：$1" >&2; exit 2 ;;
  esac
done

case "$EDITION" in
  lite | standard) ;;
  *) echo "--edition 只能是 lite 或 standard" >&2; exit 2 ;;
esac

COMPOSE_FILE="deploy/compose/docker-compose.${EDITION}.yml"
if [ ! -f "$COMPOSE_FILE" ]; then
  echo "未找到 $COMPOSE_FILE" >&2
  exit 1
fi

if ! command -v docker >/dev/null 2>&1; then
  echo "未找到 docker，请先安装 Docker 24+ 与 compose 插件" >&2
  exit 1
fi
if ! docker compose version >/dev/null 2>&1; then
  echo "未找到 docker compose 插件（docker compose version 失败）" >&2
  exit 1
fi

rand_hex() { openssl rand -hex "$1"; }

fill_if_empty() {
  local key="$1" value="$2"
  if grep -q "^${key}=$" "$ENV_FILE"; then
    sed -i "s|^${key}=$|${key}=${value}|" "$ENV_FILE"
    echo "  $key = 已生成随机值"
  fi
}

if [ ! -f "$ENV_FILE" ]; then
  echo "生成 $ENV_FILE …"
  cp deploy/compose/.env.prod.example "$ENV_FILE"
  fill_if_empty POSTGRES_PASSWORD "$(rand_hex 16)"
  fill_if_empty REDIS_PASSWORD "$(rand_hex 16)"
  fill_if_empty TDENGINE_PASSWORD "$(rand_hex 16)"
  fill_if_empty EMQX_DASHBOARD_PASSWORD "$(rand_hex 12)"
  fill_if_empty EMQX_NODE_COOKIE "$(rand_hex 32)"
  fill_if_empty MINIO_ROOT_PASSWORD "$(rand_hex 16)"
  fill_if_empty BMS_JWT_SECRET "$(rand_hex 32)"
  # 密码策略要求至少 10 位且包含 3 类字符
  fill_if_empty BMS_INIT_ADMIN_PASSWORD "Init@$(rand_hex 8)"
  chmod 600 "$ENV_FILE"
else
  echo "使用已有 $ENV_FILE（不会覆盖已有密码）"
fi

set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

: "${BMS_HOME:?缺少 BMS_HOME}"
: "${POSTGRES_DB:?缺少 POSTGRES_DB}"
: "${TDENGINE_PASSWORD:?缺少 TDENGINE_PASSWORD}"
: "${BMS_JWT_SECRET:?缺少 BMS_JWT_SECRET}"
if [ -z "${BMS_INIT_ADMIN_PASSWORD:-}" ] && [ "$SKIP_DATA" -eq 0 ]; then
  echo "BMS_INIT_ADMIN_PASSWORD 为空，无法创建管理员；请补齐或加 --skip-data" >&2
  exit 1
fi

if [ "$TLS" -eq 1 ]; then
  WEB_CONF="../nginx/${EDITION}-tls.conf"
else
  WEB_CONF="../nginx/${EDITION}.conf"
fi
sed -i "s|^WEB_NGINX_CONF=.*|WEB_NGINX_CONF=${WEB_CONF}|" "$ENV_FILE"

echo "创建目录 $BMS_HOME …"
mkdir -p "$BMS_HOME"/certs \
  "$BMS_HOME"/data/postgres "$BMS_HOME"/data/redis \
  "$BMS_HOME"/data/tdengine "$BMS_HOME"/data/tdengine-log \
  "$BMS_HOME"/data/emqx "$BMS_HOME"/data/emqx-log \
  "$BMS_HOME"/data/minio "$BMS_HOME"/data/platform \
  "$BMS_HOME"/data/platform-a "$BMS_HOME"/data/platform-b \
  "$BMS_HOME"/backups/postgres "$BMS_HOME"/backups/tdengine

if [ ! -f "$BMS_HOME/certs/server.crt" ]; then
  echo "生成自签证书（生产请替换为企业 CA 签发）…"
  CERT_ARGS=(--dir "$BMS_HOME/certs" --gateway "${BMS_PROJECT_CODE:-demo}/gw01")
  if [ -n "$HOST" ]; then
    CERT_ARGS+=(--host "$HOST")
  fi
  bash deploy/scripts/gen-prod-certs.sh "${CERT_ARGS[@]}"
else
  echo "使用已有证书 $BMS_HOME/certs/server.crt"
fi

compose() {
  docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

if [ "$BUILD" -eq 1 ]; then
  echo "构建镜像（首次可能需要 10~20 分钟）…"
  compose build
fi

echo "启动基础依赖（PostgreSQL / Redis / TDengine / EMQX / MinIO）…"
compose up -d postgres redis tdengine emqx minio

echo "等待 PostgreSQL 就绪 …"
ready=0
for _ in $(seq 1 60); do
  if compose exec -T postgres pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB" >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done
[ "$ready" -eq 1 ] || { echo "PostgreSQL 未就绪" >&2; compose logs --tail=50 postgres; exit 1; }

echo "等待 TDengine 就绪并设置 root 密码 …"
state=0
for _ in $(seq 1 60); do
  if compose exec -T tdengine taos -uroot -p"$TDENGINE_PASSWORD" -s "show databases;" >/dev/null 2>&1; then
    state=2
    break
  fi
  if compose exec -T tdengine taos -uroot -ptaosdata -s "show databases;" >/dev/null 2>&1; then
    state=1
    break
  fi
  sleep 2
done
if [ "$state" -eq 1 ]; then
  compose exec -T tdengine taos -uroot -ptaosdata \
    -s "ALTER USER root PASS '${TDENGINE_PASSWORD}';" >/dev/null
elif [ "$state" -eq 2 ]; then
  echo "TDengine root 密码已是目标值，跳过修改"
else
  echo "TDengine 未就绪" >&2
  compose logs --tail=50 tdengine
  exit 1
fi

echo "初始化 TDengine 数据库与超级表 …"
COMPOSE_FILE="$COMPOSE_FILE" ENV_FILE="$ENV_FILE" \
  TAOS_USER=root TAOS_PASSWORD="$TDENGINE_PASSWORD" \
  bash deploy/scripts/init-tdengine.sh

echo "启动平台核心服务、数据接入与前端 …"
if [ "${ANALYTICS_ENABLED:-false}" = "true" ]; then
  compose --profile ai up -d
else
  compose up -d
fi

echo "等待平台核心服务健康 …"
if [ "$EDITION" = "standard" ]; then
  PLATFORM_SERVICE="platform-a"
else
  PLATFORM_SERVICE="platform"
fi
ready=0
for _ in $(seq 1 90); do
  if compose exec -T "$PLATFORM_SERVICE" curl -fsS http://localhost:8080/actuator/health >/dev/null 2>&1; then
    ready=1
    break
  fi
  sleep 2
done
if [ "$ready" -ne 1 ]; then
  echo "平台核心服务未健康，请查看：docker compose -f $COMPOSE_FILE logs $PLATFORM_SERVICE" >&2
  exit 1
fi

if [ "$SKIP_DATA" -eq 0 ]; then
  echo "初始化首个项目与管理员 …"
  bash deploy/scripts/init-data.sh --edition "$EDITION" --env-file "$ENV_FILE"
fi

echo
echo "部署完成。"
if [ "$TLS" -eq 1 ]; then
  echo "  访问地址：https://${HOST:-localhost}"
else
  echo "  访问地址：http://${HOST:-localhost}:${HTTP_PORT}"
fi
echo "  管理员：  ${BMS_INIT_ADMIN_USERNAME:-admin} / 见 $ENV_FILE 的 BMS_INIT_ADMIN_PASSWORD"
echo "  EMQX：    http://127.0.0.1:${EMQX_DASHBOARD_PORT}/（$(grep '^EMQX_DASHBOARD_USER=' "$ENV_FILE" | cut -d= -f2)）"
echo "  数据目录：$BMS_HOME"
echo "  下一步：登录后立即修改初始密码；启用 HTTPS 请加 --tls 或替换企业证书。"
