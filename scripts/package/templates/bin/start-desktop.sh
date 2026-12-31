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
ensure_caddy_running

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
write_desktop_config "$WORKBENCH_HTTPS_ORIGIN"

APP="$(resolve_desktop_app)"
echo ">> 启动桌面壳：$APP"
# open -a 经 LaunchServices 拉起，与当前 shell 无父子关系，shell 退出后桌面壳仍存活
open -a "$APP"
for _ in $(seq 1 20); do
  if pgrep -f "$APP/Contents/MacOS/" >/dev/null 2>&1; then
    echo "桌面壳进程已启动"
    break
  fi
  sleep 0.5
done

ensure_watchdog_running
echo "就绪：${WORKBENCH_HTTPS_ORIGIN}（云端 SQLite 经隧道；守护已启用）；关闭本机入口请运行 bin/stop.sh"
