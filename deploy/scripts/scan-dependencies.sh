#!/usr/bin/env bash
# 依赖漏洞扫描（T72）
#
# 执行前端生产依赖与 Python 依赖扫描；Java 依赖给出可复制的扫描命令。
#
# 用法：
#   bash deploy/scripts/scan-dependencies.sh
#
# 结果归档到 deploy/security/ 下（目录不存在时创建）。
set -euo pipefail

cd "$(dirname "${BASH_SOURCE[0]}")/../.."

OUT_DIR="${OUT_DIR:-deploy/security}"
mkdir -p "$OUT_DIR"
stamp="$(date +%Y%m%d-%H%M%S)"
status=0

echo "== 前端生产依赖（npm audit --omit=dev）=="
if [ ! -f web/package-lock.json ]; then
  echo "缺少 web/package-lock.json；先执行：cd web && npm install --package-lock-only" >&2
  status=1
else
  if (cd web && npm audit --omit=dev --audit-level=high --json >"../$OUT_DIR/npm-audit-$stamp.json"); then
    echo "未发现 high/critical"
  else
    echo "发现 high/critical，详见 $OUT_DIR/npm-audit-$stamp.json" >&2
    status=1
  fi
  (cd web && npm audit --omit=dev) || true
fi

echo
echo "== Python 依赖（pip-audit）=="
PYTHON=""
if [ -x analytics-service/.venv/bin/python ]; then
  PYTHON="analytics-service/.venv/bin/python"
elif [ -x analytics-service/.venv/Scripts/python.exe ]; then
  PYTHON="analytics-service/.venv/Scripts/python.exe"
elif command -v python3 >/dev/null 2>&1; then
  PYTHON="python3"
fi
if [ -z "$PYTHON" ]; then
  echo "未找到 Python，跳过" >&2
  status=1
elif ! "$PYTHON" -m pip_audit --version >/dev/null 2>&1; then
  echo "未安装 pip-audit；执行：$PYTHON -m pip install pip-audit" >&2
  status=1
else
  if "$PYTHON" -m pip_audit --progress-spinner off 2>&1 | tee "$OUT_DIR/pip-audit-$stamp.txt"; then
    echo "未发现已知漏洞"
  else
    echo "发现漏洞，详见 $OUT_DIR/pip-audit-$stamp.txt" >&2
    status=1
  fi
fi

echo
echo "== Java 依赖（Maven / Gradle）=="
cat <<'EOF'
本脚本不内置 Java CVE 库（需要下载 NVD 数据，体积大）。请在 CI 或构建机执行以下任一方式：

  1) OSV-Scanner（推荐，无需 NVD）：
     gradle :platform-server:dependencies --configuration runtimeClasspath > /tmp/deps.txt
     # 用 osv-scanner 的 Maven 解析能力或把依赖清单转换为 SBOM 后扫描
     osv-scanner --sbom=build/sbom.json

  2) OWASP Dependency-Check Gradle 插件（需申请 NVD API Key）：
     plugins { id("org.owasp.dependencycheck") version "12.1.0" }
     ./gradlew dependencyCheckAnalyze

当前安全基线与处理结果见 docs/security-checklist.md 第 6 节。
EOF

echo
if [ "$status" -eq 0 ]; then
  echo "扫描完成：未发现高危漏洞。"
else
  echo "扫描完成：存在需要处理的问题（见上）。" >&2
fi
exit "$status"
