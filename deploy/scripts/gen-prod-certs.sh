#!/usr/bin/env bash
# 生成生产/内网部署用 TLS 证书（T71）
#
# 用法：
#   bash deploy/scripts/gen-prod-certs.sh --dir /opt/bms/certs --host bms.example.com
#   bash deploy/scripts/gen-prod-certs.sh --dir /opt/bms/certs --host 10.0.0.10 \
#       --gateway demo/gw01 --gateway demo/gw02
#
# 产物：
#   ca.crt / ca.key                      自签 CA（生产建议替换为企业 CA 签发）
#   server.crt / server.key              Web 入口与 EMQX 服务端证书（SAN 含 --host）
#   gw-<project>-<gw>.crt / .key         网关客户端证书（CN = "project/gw"）
#
# 约定：网关证书 CN 必须是 "{projectCode}/{gatewayCode}"（mqtt-protocol.md 2.1），
# 私钥权限 600，禁止提交到代码仓库。
set -euo pipefail

DIR="${BMS_CERT_DIR:-/opt/bms/certs}"
HOST=""
DAYS="${DAYS:-825}"
GATEWAYS=()

while [ $# -gt 0 ]; do
  case "$1" in
    --dir) DIR="$2"; shift 2 ;;
    --host) HOST="$2"; shift 2 ;;
    --gateway) GATEWAYS+=("$2"); shift 2 ;;
    --days) DAYS="$2"; shift 2 ;;
    -h | --help) sed -n '2,20p' "$0"; exit 0 ;;
    *) echo "未知参数：$1" >&2; exit 2 ;;
  esac
done

if ! command -v openssl >/dev/null 2>&1; then
  echo "未找到 openssl，请先安装" >&2
  exit 1
fi

if [ -z "$HOST" ]; then
  HOST="$(hostname -f 2>/dev/null || hostname)"
fi

mkdir -p "$DIR"
chmod 700 "$DIR"

new_ca() {
  if [ -f "$DIR/ca.crt" ] && [ -f "$DIR/ca.key" ]; then
    echo "跳过 ca（已存在）"
    return
  fi
  local cnf="$DIR/.ca.cnf"
  cat >"$cnf" <<'EOF'
[req]
prompt = no
distinguished_name = dn
x509_extensions = v3_ca

[dn]
O = BMS
OU = Platform
CN = BMS Platform CA

[v3_ca]
basicConstraints = critical, CA:TRUE, pathlen:1
keyUsage = critical, keyCertSign, cRLSign
subjectKeyIdentifier = hash
EOF
  openssl req -x509 -newkey rsa:3072 -sha256 -nodes -days "$DAYS" \
    -keyout "$DIR/ca.key" -out "$DIR/ca.crt" -config "$cnf"
  rm -f "$cnf"
  chmod 600 "$DIR/ca.key"
  chmod 644 "$DIR/ca.crt"
  echo "生成 CA：$DIR/ca.crt"
}

# new_cert <文件名> <CN> <serverAuth|clientAuth> [SAN]
new_cert() {
  local name="$1" cn="$2" eku="$3" san="${4:-}"
  if [ -f "$DIR/$name.crt" ] && [ -f "$DIR/$name.key" ]; then
    echo "跳过 $name（已存在）"
    return
  fi
  local cnf="$DIR/.$name.cnf" csr="$DIR/.$name.csr"
  {
    echo "[req]"
    echo "prompt = no"
    echo "distinguished_name = dn"
    echo "req_extensions = v3_req"
    echo "[dn]"
    echo "O = BMS"
    echo "OU = Platform"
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
    -keyout "$DIR/$name.key" -out "$csr" -config "$cnf"
  openssl x509 -req -in "$csr" -CA "$DIR/ca.crt" -CAkey "$DIR/ca.key" -CAcreateserial \
    -days "$DAYS" -sha256 -extfile "$cnf" -extensions v3_req -out "$DIR/$name.crt"
  rm -f "$cnf" "$csr"
  chmod 600 "$DIR/$name.key"
  chmod 644 "$DIR/$name.crt"
  echo "生成 $name（CN=$cn）"
}

new_ca
new_cert server "bms-server" serverAuth "DNS:$HOST,DNS:localhost,IP:127.0.0.1"

for gateway in "${GATEWAYS[@]}"; do
  if [ -z "$gateway" ] || [ "${gateway#*/}" = "$gateway" ]; then
    echo "网关参数必须是 projectCode/gatewayCode：$gateway" >&2
    exit 2
  fi
  file="gw-${gateway//\//-}"
  new_cert "$file" "$gateway" clientAuth
done

echo
echo "证书目录：$DIR"
echo "  - 平台入口（Nginx）使用 server.crt / server.key"
echo "  - EMQX 使用 server.crt / server.key / ca.crt"
echo "  - 每个网关使用各自的 gw-*.crt / gw-*.key，CN 必须与项目编码/网关编码一致"
echo "  - 生产环境请用企业 CA 签发的证书替换自签证书，并妥善保管 ca.key"
