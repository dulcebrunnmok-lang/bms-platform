#!/usr/bin/env bash
# 默认密码与密钥检查（T72）
#
# 用法：
#   bash deploy/scripts/check-default-passwords.sh
#   ENV_FILE=/opt/bms/.env bash deploy/scripts/check-default-passwords.sh
#
# 退出码：0 全部通过；1 存在必须修复的问题（空值、示例密码、弱密钥、.env 权限过宽）。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

ENV_FILE="${ENV_FILE:-deploy/compose/.env}"
if [ ! -f "$ENV_FILE" ]; then
  echo "未找到 $ENV_FILE" >&2
  exit 1
fi

set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

fail=0

fail_item() {
  echo "  [FAIL] $1"
  fail=1
}

pass_item() { echo "  [ OK ] $1"; }

require_non_empty() {
  local key="$1"
  local value="${!key:-}"
  if [ -z "$value" ]; then
    fail_item "$key 为空"
  else
    pass_item "$key 已设置"
  fi
}

forbid_values() {
  local key="$1"
  shift
  local value="${!key:-}"
  local bad
  for bad in "$@"; do
    if [ "$value" = "$bad" ]; then
      fail_item "$key 使用了示例/默认值：$bad"
      return
    fi
  done
  pass_item "$key 不是已知默认值"
}

require_min_length() {
  local key="$1" min="$2"
  local value="${!key:-}"
  if [ "${#value}" -lt "$min" ]; then
    fail_item "$key 长度不足 $min（当前 ${#value}）"
  else
    pass_item "$key 长度满足 ≥ $min"
  fi
}

echo "检查 $ENV_FILE …"

require_non_empty POSTGRES_PASSWORD
require_non_empty REDIS_PASSWORD
require_non_empty TDENGINE_PASSWORD
require_non_empty MINIO_ROOT_PASSWORD
require_non_empty EMQX_DASHBOARD_PASSWORD
require_non_empty BMS_JWT_SECRET

forbid_values POSTGRES_PASSWORD "postgres" "password" "123456" "bms_dev_only"
forbid_values REDIS_PASSWORD "redis" "password" "123456"
forbid_values TDENGINE_PASSWORD "taosdata" "password" "123456"
forbid_values MINIO_ROOT_PASSWORD "minioadmin" "minio" "123456"
forbid_values EMQX_DASHBOARD_PASSWORD "public" "admin" "123456"
forbid_values BMS_INIT_ADMIN_PASSWORD "admin" "admin123" "ChangeMe_12345!" "Init@12345678"

require_min_length BMS_JWT_SECRET 32
require_min_length MINIO_ROOT_PASSWORD 8
require_min_length POSTGRES_PASSWORD 12
require_min_length REDIS_PASSWORD 12
require_min_length TDENGINE_PASSWORD 12

if [ -n "${BMS_INIT_ADMIN_PASSWORD:-}" ]; then
  echo "  [WARN] BMS_INIT_ADMIN_PASSWORD 仍保存在 .env：登录后请立即修改密码并删除该项"
  if [ "${#BMS_INIT_ADMIN_PASSWORD}" -lt 10 ]; then
    fail_item "初始管理员密码长度不足 10"
  fi
fi

perm="$(stat -c '%a' "$ENV_FILE" 2>/dev/null || echo "")"
if [ -n "$perm" ]; then
  if [ "$perm" != "600" ] && [ "$perm" != "400" ]; then
    fail_item ".env 权限为 $perm，应为 600"
  else
    pass_item ".env 权限为 $perm"
  fi
fi

echo
if [ "$fail" -eq 1 ]; then
  echo "检查未通过：请修复上面的 FAIL 项后重新执行。" >&2
  exit 1
fi
echo "检查通过：未发现默认密码与弱密钥。"
