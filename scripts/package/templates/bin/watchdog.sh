#!/usr/bin/env bash
# 本机入口守护：保持 SSH 隧道、云端 sidecar 与本机 Caddy 可用，断网/休眠恢复后自动重连
set -uo pipefail
# shellcheck disable=SC1091
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
ensure_run_dir
load_cloud_env
load_desktop_env

PIDF="$(watchdog_pid_file)"
if [[ -f "$PIDF" ]]; then
  old="$(cat "$PIDF" 2>/dev/null || true)"
  if [[ -n "$old" && "$old" != "$$" ]] && kill -0 "$old" 2>/dev/null; then
    exit 0
  fi
fi
echo "$$" >"$PIDF"
trap '[[ "$(cat "$PIDF" 2>/dev/null || true)" == "$$" ]] && rm -f "$PIDF"' EXIT

INTERVAL="${WORKBENCH_WATCHDOG_INTERVAL:-5}"
TUNNEL_RETRY_INTERVAL="${WORKBENCH_WATCHDOG_TUNNEL_RETRY:-5}"
REMOTE_RETRY_INTERVAL="${WORKBENCH_WATCHDOG_REMOTE_RETRY:-30}"
last_tunnel_try=0
last_remote_try=0

log_ts "守护启动 pid=$$ interval=${INTERVAL}s tunnel=${WORKBENCH_LOCAL_PORT} https=${WORKBENCH_HTTPS_PORT}"

while true; do
  now="$(date +%s)"

  if ! port_listening "$WORKBENCH_LOCAL_PORT"; then
    if (( now - last_tunnel_try >= TUNNEL_RETRY_INTERVAL )); then
      log_ts "隧道端口 ${WORKBENCH_LOCAL_PORT} 未监听，重新拉起 SSH 隧道"
      stop_tunnel
      if start_tunnel_process; then
        log_ts "SSH 隧道已恢复 (pid=$(cat "$(tunnel_pid_file)" 2>/dev/null || true))"
      else
        log_ts "SSH 隧道拉起失败（网络可能尚未恢复），稍后重试"
      fi
      last_tunnel_try="$now"
    fi
  elif ! tunnel_api_ok; then
    if (( now - last_tunnel_try >= TUNNEL_RETRY_INTERVAL )); then
      log_ts "隧道端口在监听但 API 不可用，重启 SSH 隧道"
      stop_tunnel
      if start_tunnel_process; then
        log_ts "SSH 隧道已重建 (pid=$(cat "$(tunnel_pid_file)" 2>/dev/null || true))"
      fi
      last_tunnel_try="$now"
    fi
    if ! tunnel_api_ok && (( now - last_remote_try >= REMOTE_RETRY_INTERVAL )); then
      log_ts "隧道 API 仍不可用，尝试确保云端 sidecar 运行"
      ensure_remote_sidecar_running || true
      last_remote_try="$now"
    fi
  fi

  if ! port_listening "$WORKBENCH_HTTPS_PORT" || ! https_reachable; then
    log_ts "本机 HTTPS 入口不可达，重新拉起 Caddy"
    if ensure_caddy_running; then
      log_ts "Caddy 已恢复 (pid=$(cat "$(caddy_pid_file)" 2>/dev/null || true))"
    fi
  fi

  sleep "$INTERVAL"
done
