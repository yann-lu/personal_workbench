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
  old=$(cat "$CPIDF" 2>/dev/null || true)
  if [[ -n "$old" ]] && kill -0 "$old" 2>/dev/null && port_listening "$WORKBENCH_HTTPS_PORT"; then
    echo "Caddy 已在运行 (pid=$old)，${WORKBENCH_HTTPS_ORIGIN}"
    need_caddy=0
  else
    if [[ -n "$old" ]]; then
      kill "$old" 2>/dev/null || true
    fi
    rm -f "$CPIDF"
  fi
fi

if [[ "$need_caddy" -eq 1 ]]; then
  existing="$(pid_on_port "$WORKBENCH_HTTPS_PORT")"
  if [[ -n "$existing" ]]; then
    echo "$existing" >"$CPIDF"
    echo "HTTPS 端口 $WORKBENCH_HTTPS_PORT 已在监听 (pid=$existing)，跳过启动 Caddy"
    need_caddy=0
  fi
fi

if [[ "$need_caddy" -eq 1 ]]; then
  CF="$PKG_ROOT/config/desktop-https/Caddyfile"
  [[ -f "$CF" ]] || die "缺少 ${CF}：请先运行 bin/setup-desktop-https.sh"
  echo ">> 启动 Caddy：${WORKBENCH_HTTPS_ORIGIN} -> 127.0.0.1:${WORKBENCH_LOCAL_PORT}"
  # nohup + 重定向 stdio：父 shell 退出后 Caddy 仍存活
  (
    cd "$PKG_ROOT/config/desktop-https"
    nohup "$CADDY" run --config "$CF" >>"$PKG_ROOT/logs/caddy-desktop.log" 2>&1 </dev/null &
    echo $! >"$CPIDF"
  )
  disown 2>/dev/null || true
  if ! wait_port "$WORKBENCH_HTTPS_PORT" 40; then
    die "Caddy 未监听 ${WORKBENCH_HTTPS_PORT}。查看 $PKG_ROOT/logs/caddy-desktop.log"
  fi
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

echo "就绪：${WORKBENCH_HTTPS_ORIGIN}（云端 SQLite 经隧道）；关闭本机入口请运行 bin/stop.sh"
