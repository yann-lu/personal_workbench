#!/usr/bin/env bash
set -euo pipefail
# shellcheck disable=SC1091
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
ensure_run_dir

stop_pid_file() {
  local f="$1" label="$2"
  if [[ -f "$f" ]]; then
    local pid
    pid=$(cat "$f" || true)
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
      echo "已停止 $label (pid=$pid)"
    fi
    rm -f "$f"
  fi
}

stop_pid_file "$(tunnel_pid_file)" "SSH 隧道"
stop_pid_file "$(local_pid_file)" "本地 JAR"
stop_pid_file "$(caddy_pid_file)" "HTTPS 反向代理 (Caddy)"

if [[ -f "$PKG_ROOT/config/cloud.env" ]]; then
  # shellcheck disable=SC1090
  set -a; source "$PKG_ROOT/config/cloud.env"; set +a
  CTL="$PKG_ROOT/scripts/remote-sidecar.sh"
  if [[ -x "$CTL" && -n "${WORKBENCH_SSH_HOST:-}" ]]; then
  echo ">> 不停止云端 sidecar（保留线上只读/迁移后实例）；若需停止请 SSH 后执行 sidecar/stop.sh"
  fi
fi

echo "本机入口已释放。"