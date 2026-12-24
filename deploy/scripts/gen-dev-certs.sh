#!/usr/bin/env bash
# 生成开发环境 TLS 证书（任务 T03）
#
# 用法：
#   bash deploy/scripts/gen-dev-certs.sh          # 已存在的证书跳过，只补缺失的（幂等）
#   bash deploy/scripts/gen-dev-certs.sh --force  # 全部重新生成
#
# 产物目录：deploy/certs/（已被 .gitignore 忽略，禁止提交）
#   ca.crt / ca.key            开发 CA
#   server.crt / server.key    EMQX 服务端证书（8883），SAN 含 localhost / emqx / 127.0.0.1
#   svc-ingest / svc-control / svc-ops
#                              平台服务客户端证书，CN 即 MQTT 用户名
#   gw-demo-gw01               示例网关客户端证书，CN = demo/gw01
#
# 约定（mqtt-protocol 2.1）：
#   网关证书 CN 必须是 "{projectCode}/{gatewayCode}"，与 ACL 中 ${username} 规则对应；
#   网关连接时 Client ID 使用 gw-{projectCode}-{gatewayCode}。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

CERT_DIR="${CERT_DIR:-deploy/certs}"
DAYS="${DAYS:-825}"
FORCE=0

for arg in "$@"; do
  case "$arg" in
    --force) FORCE=1 ;;
    -h | --help)
      sed -n '2,20p' "$0"
      exit 0
      ;;
    *)
      echo "未知参数：$arg" >&2
      exit 2
      ;;
  esac
done

if ! command -v openssl >/dev/null 2>&1; then
  echo "未找到 openssl。Linux 请安装 openssl；Windows 可直接使用 Git Bash 自带的 openssl。" >&2
  exit 1
fi

mkdir -p "$CERT_DIR"

skip() {
  [ "$FORCE" -eq 0 ] && [ -f "$CERT_DIR/$1.crt" ] && [ -f "$CERT_DIR/$1.key" ]
}

new_ca() {
  if skip ca; then
    echo "跳过 ca（已存在）"
    return
  fi
  # 用配置文件而非 -subj：Git Bash 会把以 / 开头的参数误当成路径（MSYS 路径转换）
  local cnf="$CERT_DIR/.ca.cnf"
  cat >"$cnf" <<'EOF'
[req]
prompt = no
distinguished_name = dn
x509_extensions = v3_ca

[dn]
O = BMS
OU = Dev
CN = BMS Dev CA

[v3_ca]
basicConstraints = critical, CA:TRUE, pathlen:1
keyUsage = critical, keyCertSign, cRLSign
subjectKeyIdentifier = hash
EOF
  openssl req -x509 -newkey rsa:2048 -sha256 -nodes -days "$DAYS" \
    -keyout "$CERT_DIR/ca.key" -out "$CERT_DIR/ca.crt" -config "$cnf"
  rm -f "$cnf"
  echo "生成 ca（CN=BMS Dev CA）"
}

# new_cert <文件名> <CN> <serverAuth|clientAuth> [SAN]
new_cert() {
  local name="$1" cn="$2" eku="$3" san="${4:-}"
  if skip "$name"; then
    echo "跳过 $name（已存在）"
    return
  fi

  local cnf="$CERT_DIR/.$name.cnf" csr="$CERT_DIR/.$name.csr"
  {
    echo "[req]"
    echo "prompt = no"
    echo "distinguished_name = dn"
    echo "req_extensions = v3_req"
    echo "[dn]"
    echo "O = BMS"
    echo "OU = Dev"
    echo "CN = $cn"
    echo "[v3_req]"
    echo "basicConstraints = critical, CA:FALSE"
    echo "keyUsage = critical, digitalSignature, keyEncipherment"
    echo "extendedKeyUsage = $eku"
    if [ -n "$san" ]; then
      echo "subjectAltName = $san"
    fi
  } >"$cnf"

  openssl req -new -newkey rsa:2048 -sha256 -nodes \
    -keyout "$CERT_DIR/$name.key" -out "$csr" -config "$cnf"
  openssl x509 -req -in "$csr" \
    -CA "$CERT_DIR/ca.crt" -CAkey "$CERT_DIR/ca.key" -CAcreateserial \
    -days "$DAYS" -sha256 -extfile "$cnf" -extensions v3_req \
    -out "$CERT_DIR/$name.crt"
  rm -f "$cnf" "$csr"
  echo "生成 $name（CN=$cn）"
}

new_ca
new_cert server "emqx" serverAuth "DNS:localhost,DNS:emqx,IP:127.0.0.1"
new_cert svc-ingest "svc-ingest" clientAuth
new_cert svc-control "svc-control" clientAuth
new_cert svc-ops "svc-ops" clientAuth
new_cert gw-demo-gw01 "demo/gw01" clientAuth

# 开发环境放宽私钥权限，便于容器内非 root 用户读取；生产环境必须收紧为 600 并限制属主
chmod 644 "$CERT_DIR"/*.crt "$CERT_DIR"/*.key 2>/dev/null || true

cat <<'EOF'

完成。证书位于 deploy/certs/（已被 .gitignore 忽略，不要提交）。
  - EMQX 使用 server.crt / server.key / ca.crt，其余为客户端证书。
  - 示例网关连接参数：Client ID = gw-demo-gw01，用户名由证书 CN 决定（demo/gw01）。
  - 新增网关时重新执行本脚本并补充 new_cert 行，CN 必须是 "{projectCode}/{gatewayCode}"。
EOF
