#!/usr/bin/env bash
set -euo pipefail

PKG_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export PKG_ROOT

die() { echo "ERROR: $*" >&2; exit 1; }

resolve_java() {
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/java" ]]; then
    echo "${JAVA_HOME}/bin/java"
    return
  fi
  if command -v java >/dev/null 2>&1; then
    command -v java
    return
  fi
  die "未找到 Java 17+。请安装 Corretto 17 并设置 JAVA_HOME，或把 java 加入 PATH。"
}

load_cloud_env() {
  local f="$PKG_ROOT/config/cloud.env"
  [[ -f "$f" ]] || die "缺少 ${f}：请从 config/cloud.env.example 复制并填写 SSH 信息。"
  # shellcheck disable=SC1090
  set -a; source "$f"; set +a
  : "${WORKBENCH_SSH_HOST:?}"
  : "${WORKBENCH_REMOTE_SIDECAR_PORT:=18080}"
  : "${WORKBENCH_LOCAL_PORT:=19080}"
  : "${WORKBENCH_REMOTE_ROOT:=/opt/personal-workbench}"
  : "${WORKBENCH_REMOTE_SIDECAR_DIR:=$WORKBENCH_REMOTE_ROOT/sidecar}"
}

tunnel_pid_file() { echo "$PKG_ROOT/run/ssh-tunnel.pid"; }
local_pid_file() { echo "$PKG_ROOT/run/local.jar.pid"; }
caddy_pid_file() { echo "$PKG_ROOT/run/caddy-desktop.pid"; }

load_desktop_env() {
  local f="$PKG_ROOT/config/desktop.env"
  if [[ -f "$f" ]]; then
    # shellcheck disable=SC1090
    set -a; source "$f"; set +a
  fi
  : "${WORKBENCH_HTTPS_HOST:=127.0.0.1}"
  : "${WORKBENCH_HTTPS_PORT:=18443}"
  : "${WORKBENCH_LOCAL_PORT:=19080}"
  export WORKBENCH_HTTPS_HOST WORKBENCH_HTTPS_PORT WORKBENCH_LOCAL_PORT
  WORKBENCH_HTTPS_ORIGIN="https://${WORKBENCH_HTTPS_HOST}:${WORKBENCH_HTTPS_PORT}/"
  export WORKBENCH_HTTPS_ORIGIN
}

resolve_mkcert() {
  if [[ -n "${WORKBENCH_MKCERT_BIN:-}" && -x "${WORKBENCH_MKCERT_BIN}" ]]; then
    echo "$WORKBENCH_MKCERT_BIN"
    return
  fi
  command -v mkcert >/dev/null 2>&1 || die "未找到 mkcert。请执行：brew install mkcert"
  command -v mkcert
}

# mkcert 会调用 keytool 读写 Java 信任库，且按 "$JAVA_HOME/lib/security/cacerts" 拼路径。
# Homebrew 的 /opt/homebrew/opt/openjdk 只是前缀目录（真正的 Home 在 libexec/.../Contents/Home），
# 用它当 JAVA_HOME 时 keystore 路径为空，keytool 报 "Keystore file does not exist:"。
java_home_for_keytool() {
  local home="${1:-}"
  [[ -n "$home" && -x "$home/bin/keytool" && -f "$home/lib/security/cacerts" ]]
}

resolve_keytool_java_home() {
  local candidate
  if java_home_for_keytool "${JAVA_HOME:-}"; then
    echo "$JAVA_HOME"
    return 0
  fi
  if [[ -x /usr/libexec/java_home ]]; then
    candidate="$(/usr/libexec/java_home -v 17 2>/dev/null || true)"
    if java_home_for_keytool "$candidate"; then
      echo "$candidate"
      return 0
    fi
  fi
  for candidate in \
    "/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home" \
    "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"; do
    if java_home_for_keytool "$candidate"; then
      echo "$candidate"
      return 0
    fi
  done
  return 1
}

port_listening() {
  lsof -nP -iTCP:"$1" -sTCP:LISTEN >/dev/null 2>&1
}

pid_on_port() {
  lsof -nP -tiTCP:"$1" -sTCP:LISTEN 2>/dev/null | head -n 1 || true
}

wait_port() {
  local port="$1" tries="${2:-20}" i
  for ((i = 1; i <= tries; i++)); do
    port_listening "$port" && return 0
    sleep 0.5
  done
  return 1
}

resolve_caddy() {
  if [[ -n "${WORKBENCH_CADDY_BIN:-}" && -x "${WORKBENCH_CADDY_BIN}" ]]; then
    echo "$WORKBENCH_CADDY_BIN"
    return
  fi
  if [[ -x /Applications/ServBay/bin/caddy ]]; then
    echo /Applications/ServBay/bin/caddy
    return
  fi
  command -v caddy >/dev/null 2>&1 || die "未找到 caddy"
  command -v caddy
}

resolve_desktop_app() {
  if [[ -n "${WORKBENCH_DESKTOP_APP:-}" && -d "${WORKBENCH_DESKTOP_APP}" ]]; then
    echo "$WORKBENCH_DESKTOP_APP"
    return
  fi
  local candidate
  for candidate in \
    "$HOME/workspace/luyan_workspace/personal-workbench/desktop/dist/mac-arm64/Personal Workbench.app" \
    "$PKG_ROOT/desktop/Personal Workbench.app"; do
    if [[ -d "$candidate" ]]; then
      echo "$candidate"
      return
    fi
  done
  die "未找到 Personal Workbench.app。请在 config/desktop.env 设置 WORKBENCH_DESKTOP_APP。"
}

ensure_run_dir() { mkdir -p "$PKG_ROOT/run" "$PKG_ROOT/data" "$PKG_ROOT/uploads" "$PKG_ROOT/logs" "$PKG_ROOT/config/desktop-https/certs"; }

# 更新 ~/.workbench-desktop.json 的 cloudUrl/trustedOrigin，保留其余字段。
# 优先用 node；非交互 shell（如新开终端未加载 nvm）里没有 node 时退回系统 python3。
write_desktop_config() {
  local origin="$1" file="$HOME/.workbench-desktop.json"
  if command -v node >/dev/null 2>&1; then
    node - "$origin" "$file" <<'NODE'
const fs = require('node:fs')
const [origin, file] = process.argv.slice(2)
let cfg = {}
try { cfg = JSON.parse(fs.readFileSync(file, 'utf8')) } catch {}
cfg.cloudUrl = origin
cfg.trustedOrigin = origin
fs.writeFileSync(file, `${JSON.stringify(cfg, null, 2)}\n`, 'utf8')
console.log(`已更新 ${file}`)
NODE
    return
  fi
  if command -v python3 >/dev/null 2>&1; then
    python3 - "$origin" "$file" <<'PY'
import json, sys
origin, file = sys.argv[1], sys.argv[2]
cfg = {}
try:
    with open(file, encoding='utf-8') as fh:
        cfg = json.load(fh)
except Exception:
    pass
cfg['cloudUrl'] = origin
cfg['trustedOrigin'] = origin
with open(file, 'w', encoding='utf-8') as fh:
    json.dump(cfg, fh, indent=2, ensure_ascii=False)
    fh.write('\n')
print(f'已更新 {file}')
PY
    return
  fi
  die "需要 node 或 python3 写入 ${file}"
}
