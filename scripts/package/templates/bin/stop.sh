#!/usr/bin/env bash
set -euo pipefail
# shellcheck disable=SC1091
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
ensure_run_dir
load_desktop_env

stop_pid_file() {
  local f="$1" label="$2" port="${3:-}" pattern="${4:-}"
  if [[ -f "$f" ]]; then
    local pid
    pid=$(cat "$f" 2>/dev/null || true)
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
      echo "已停止 $label (pid=$pid)"
    fi
    rm -f "$f"
  fi
  # pid 文件丢失/过期时按监听端口兜底；只杀命令匹配的进程，避免误杀同端口其他程序
  if [[ -n "$port" ]]; then
    local owner cmd
    owner="$(pid_on_port "$port")"
    if [[ -n "$owner" ]]; then
      cmd="$(ps -p "$owner" -o command= 2>/dev/null || true)"
      if [[ -n "$pattern" && "$cmd" != *"$pattern"* ]]; then
        echo "端口 $port 被其他进程占用 (pid=$owner: $cmd)，跳过"
      else
        kill "$owner" 2>/dev/null || true
        echo "已停止 $label (端口 $port, pid=$owner)"
      fi
    fi
  fi
}

stop_watchdog
stop_pid_file "$(tunnel_pid_file)" "SSH 隧道" "${WORKBENCH_LOCAL_PORT:-19080}" "ssh"
stop_pid_file "$(local_pid_file)" "本地 JAR"
stop_pid_file "$(caddy_pid_file)" "HTTPS 反向代理 (Caddy)" "${WORKBENCH_HTTPS_PORT:-18443}" "caddy"

if [[ -f "$PKG_ROOT/config/cloud.env" ]]; then
  # shellcheck disable=SC1090
  set -a; source "$PKG_ROOT/config/cloud.env"; set +a
  CTL="$PKG_ROOT/scripts/remote-sidecar.sh"
  if [[ -x "$CTL" && -n "${WORKBENCH_SSH_HOST:-}" ]]; then
  echo ">> 不停止云端 sidecar（保留线上只读/迁移后实例）；若需停止请 SSH 后执行 sidecar/stop.sh"
  fi
fi

echo "本机入口已释放。"
