#!/usr/bin/env bash
# 一键：SSH 隧道 + HTTPS 反向代理 + 写入 ~/.workbench-desktop.json + 启动桌面壳
set -euo pipefail
# shellcheck disable=SC1091
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
ensure_run_dir
load_cloud_env
load_desktop_env

BIN_DIR="$(cd "$(dirname "$0")" && pwd)"

echo ">> 确保 SSH 隧道与云端 sidecar"
"$BIN_DIR/start-cloud.sh"

echo ">> 确保本机 HTTPS 入口"
"$BIN_DIR/setup-desktop-https.sh"
CADDY="$(resolve_caddy)"
CPIDF="$(caddy_pid_file)"
need_caddy=1
if [[ -f "$CPIDF" ]]; then
  old=$(cat "$CPIDF" || true)
  if [[ -n "$old" ]] && kill -0 "$old" 2>/dev/null; then
    echo "Caddy 已在运行 (pid=$old)，${WORKBENCH_HTTPS_ORIGIN}"
    need_caddy=0
  else
    rm -f "$CPIDF"
  fi
fi

if [[ "$need_caddy" -eq 1 ]]; then
  CF="$PKG_ROOT/config/desktop-https/Caddyfile"
  echo ">> 启动 Caddy：${WORKBENCH_HTTPS_ORIGIN} -> 127.0.0.1:${WORKBENCH_LOCAL_PORT}"
  pushd "$PKG_ROOT/config/desktop-https" >/dev/null
  "$CADDY" run --config "$CF" >>"$PKG_ROOT/logs/caddy-desktop.log" 2>&1 &
  echo $! >"$CPIDF"
  disown
  popd >/dev/null
  sleep 2
fi

CURL_TLS=()
if [[ -f "$(mkcert -CAROOT 2>/dev/null)/rootCA.pem" ]]; then
  CURL_TLS=(--cacert "$(mkcert -CAROOT)/rootCA.pem")
elif [[ -f "$PKG_ROOT/config/desktop-https/certs/workbench.pem" ]]; then
  CURL_TLS=(--cacert "$PKG_ROOT/config/desktop-https/certs/workbench.pem")
fi
if ! curl -sf "${CURL_TLS[@]}" "${WORKBENCH_HTTPS_ORIGIN%/}/api/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' >/dev/null; then
  die "HTTPS 入口未就绪。查看 $PKG_ROOT/logs/caddy-desktop.log；若证书不受信请先运行 bin/setup-desktop-https.sh（mkcert -install）。"
fi

echo ">> 写入 ~/.workbench-desktop.json（保留已有 allowedRoots / targets 等）"
node - "$WORKBENCH_HTTPS_ORIGIN" <<'NODE'
const fs = require('node:fs')
const os = require('node:os')
const origin = process.argv[2]
const file = `${os.homedir()}/.workbench-desktop.json`
let cfg = {}
try { cfg = JSON.parse(fs.readFileSync(file, 'utf8')) } catch {}
cfg.cloudUrl = origin
cfg.trustedOrigin = origin
fs.writeFileSync(file, `${JSON.stringify(cfg, null, 2)}\n`, 'utf8')
console.log(`已更新 ${file}`)
NODE

APP="$(resolve_desktop_app)"
echo ">> 启动桌面壳：$APP"
open -a "$APP"

echo "就绪：${WORKBENCH_HTTPS_ORIGIN}（云端 SQLite 经隧道）；关闭本机入口请运行 bin/stop.sh"