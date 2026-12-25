#!/usr/bin/env bash
# 初始化首个项目与管理员账号（T71）
#
# 平台没有开放"首个用户"注册接口；部署完成后由本脚本在 PostgreSQL 中幂等创建：
#   项目（code = BMS_PROJECT_CODE）
#   管理员用户（用户名 = BMS_INIT_ADMIN_USERNAME，密码 = BMS_INIT_ADMIN_PASSWORD）
#   ADMIN 角色，绑定全部权限码，数据权限为整个项目
#
# 用法：
#   bash deploy/scripts/init-data.sh --edition lite
#   bash deploy/scripts/init-data.sh --edition standard --reset-password
#
# 登录后请立即在"用户管理"中修改初始密码，并从 .env 删除 BMS_INIT_ADMIN_PASSWORD。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

EDITION="${BMS_EDITION:-lite}"
ENV_FILE="${ENV_FILE:-deploy/compose/.env}"
RESET_PASSWORD=0

while [ $# -gt 0 ]; do
  case "$1" in
    --edition) EDITION="$2"; shift 2 ;;
    --env-file) ENV_FILE="$2"; shift 2 ;;
    --reset-password) RESET_PASSWORD=1; shift ;;
    -h | --help) sed -n '2,18p' "$0"; exit 0 ;;
    *) echo "未知参数：$1" >&2; exit 2 ;;
  esac
done

COMPOSE_FILE="deploy/compose/docker-compose.${EDITION}.yml"
if [ ! -f "$ENV_FILE" ]; then
  echo "未找到 $ENV_FILE，请先执行 deploy/scripts/init-deploy.sh" >&2
  exit 1
fi
if [ ! -f "$COMPOSE_FILE" ]; then
  echo "未找到 $COMPOSE_FILE（edition=$EDITION）" >&2
  exit 1
fi

set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

: "${POSTGRES_DB:?缺少 POSTGRES_DB}"
: "${POSTGRES_USER:?缺少 POSTGRES_USER}"
: "${BMS_PROJECT_CODE:?缺少 BMS_PROJECT_CODE}"
: "${BMS_PROJECT_NAME:=示例项目}"
: "${BMS_INIT_ADMIN_USERNAME:?缺少 BMS_INIT_ADMIN_USERNAME}"
: "${BMS_INIT_ADMIN_PASSWORD:?缺少 BMS_INIT_ADMIN_PASSWORD（init-deploy.sh 会生成）}"

now="$(date +%s%3N)"
project_id="${now}${RANDOM}"
admin_id="${now}${RANDOM}"
role_id="${now}${RANDOM}"
scope_id="${now}${RANDOM}"

compose() {
  docker compose --env-file "$ENV_FILE" -f "$COMPOSE_FILE" "$@"
}

echo "初始化项目 $BMS_PROJECT_CODE 与管理员 $BMS_INIT_ADMIN_USERNAME …"

compose exec -T postgres psql -v ON_ERROR_STOP=1 \
  -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
  -v project_id="$project_id" \
  -v project_code="$BMS_PROJECT_CODE" \
  -v project_name="$BMS_PROJECT_NAME" \
  -v admin_id="$admin_id" \
  -v admin_username="$BMS_INIT_ADMIN_USERNAME" \
  -v admin_password="$BMS_INIT_ADMIN_PASSWORD" \
  -v role_id="$role_id" \
  -v scope_id="$scope_id" <<'SQL'
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 项目（租户根）
INSERT INTO project (id, code, name, timezone, status, created_at, updated_at, version)
SELECT :'project_id'::bigint, :'project_code', :'project_name', 'Asia/Shanghai', 'ACTIVE', now(), now(), 0
WHERE NOT EXISTS (SELECT 1 FROM project WHERE code = :'project_code');

-- 管理员用户（密码用 PostgreSQL pgcrypto 的 bcrypt，与 Spring BCryptPasswordEncoder 兼容）
INSERT INTO iam_user (id, username, display_name, password_hash, enabled, failed_login_count,
                      password_changed_at, created_at, updated_at, version, deleted)
SELECT :'admin_id'::bigint, :'admin_username', '系统管理员',
       crypt(:'admin_password', gen_salt('bf', 10)), TRUE, 0, now(), now(), now(), 0, FALSE
WHERE NOT EXISTS (SELECT 1 FROM iam_user WHERE lower(username) = lower(:'admin_username'));

-- ADMIN 角色
INSERT INTO iam_role (id, project_id, code, name, description, created_at, updated_at, version, deleted)
SELECT :'role_id'::bigint, p.id, 'ADMIN', '项目管理员', '部署初始化创建，拥有全部权限码', now(), now(), 0, FALSE
FROM project p
WHERE p.code = :'project_code'
  AND NOT EXISTS (SELECT 1 FROM iam_role r
                  WHERE r.project_id = p.id AND r.code = 'ADMIN' AND r.deleted = FALSE);

-- 用户绑定 ADMIN
INSERT INTO iam_user_role (user_id, role_id)
SELECT u.id, r.id
FROM iam_user u, iam_role r, project p
WHERE lower(u.username) = lower(:'admin_username')
  AND r.code = 'ADMIN' AND r.project_id = p.id AND p.code = :'project_code'
  AND NOT EXISTS (SELECT 1 FROM iam_user_role ur WHERE ur.user_id = u.id AND ur.role_id = r.id);

-- ADMIN 绑定全部权限码（后续模块迁移新增的权限码需重新执行本脚本或手工授权）
INSERT INTO iam_role_permission (role_id, permission_code)
SELECT r.id, perm.code
FROM iam_role r, project p, iam_permission perm
WHERE r.project_id = p.id AND p.code = :'project_code' AND r.code = 'ADMIN'
  AND NOT EXISTS (SELECT 1 FROM iam_role_permission rp
                  WHERE rp.role_id = r.id AND rp.permission_code = perm.code);

-- 数据权限：整个项目
INSERT INTO iam_role_data_scope (id, project_id, role_id, space_id, created_at)
SELECT :'scope_id'::bigint, r.project_id, r.id, NULL, now()
FROM iam_role r, project p
WHERE r.project_id = p.id AND p.code = :'project_code' AND r.code = 'ADMIN'
  AND NOT EXISTS (SELECT 1 FROM iam_role_data_scope ds
                  WHERE ds.role_id = r.id AND ds.space_id IS NULL);

SELECT p.id AS project_id, p.code, u.username, r.code AS role
FROM project p, iam_user u, iam_role r
WHERE p.code = :'project_code'
  AND lower(u.username) = lower(:'admin_username')
  AND r.project_id = p.id AND r.code = 'ADMIN';
SQL

if [ "$RESET_PASSWORD" -eq 1 ]; then
  echo "重置管理员密码 …"
  compose exec -T postgres psql -v ON_ERROR_STOP=1 \
    -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
    -v admin_username="$BMS_INIT_ADMIN_USERNAME" \
    -v admin_password="$BMS_INIT_ADMIN_PASSWORD" <<'SQL'
UPDATE iam_user
SET password_hash = crypt(:'admin_password', gen_salt('bf', 10)),
    failed_login_count = 0,
    locked_until = NULL,
    password_changed_at = now(),
    updated_at = now(),
    version = version + 1
WHERE lower(username) = lower(:'admin_username');
SQL
fi

echo "完成。登录用户名：$BMS_INIT_ADMIN_USERNAME（项目 $BMS_PROJECT_CODE）"
echo "请登录后立即修改初始密码，并从 $ENV_FILE 删除 BMS_INIT_ADMIN_PASSWORD。"
