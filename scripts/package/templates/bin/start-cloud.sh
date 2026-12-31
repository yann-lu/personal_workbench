#!/usr/bin/env bash
# 默认模式：SSH 隧道访问云端 sidecar（新版 JAR，同机 SQLite）
set -euo pipefail
# shellcheck disable=SC1091
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
load_cloud_env
ensure_run_dir

JAR="$PKG_ROOT/app/personal-workbench-backend.jar"
[[ -f "$JAR" ]] || die "缺少 $JAR"

REMOTE_CTL="$PKG_ROOT/scripts/remote-sidecar.sh"
[[ -x "$REMOTE_CTL" ]] || die "缺少 $REMOTE_CTL"

export WORKBENCH_SSH_HOST WORKBENCH_REMOTE_ROOT WORKBENCH_REMOTE_SIDECAR_DIR WORKBENCH_REMOTE_SIDECAR_PORT
echo ">> 同步 JAR 并确保云端 sidecar 127.0.0.1:${WORKBENCH_REMOTE_SIDECAR_PORT} 运行"
"$REMOTE_CTL" ensure-up "$JAR"

if port_listening "$WORKBENCH_LOCAL_PORT" && tunnel_api_ok; then
  echo "SSH 隧道已在运行 (pid=$(pid_on_port "$WORKBENCH_LOCAL_PORT"))，http://127.0.0.1:$WORKBENCH_LOCAL_PORT/"
else
  # pid 文件残留、进程已退出或 API 不通：清理后重建
  stop_tunnel
  echo ">> 建立 SSH 本地端口转发 $WORKBENCH_LOCAL_PORT -> 127.0.0.1:$WORKBENCH_REMOTE_SIDECAR_PORT"
  if ! start_tunnel_process; then
    echo "SSH 隧道端口 $WORKBENCH_LOCAL_PORT 未监听，请检查 $PKG_ROOT/logs/ssh-tunnel.log 与 SSH 连接" >&2
    exit 1
  fi
fi

if ! curl -sf "http://127.0.0.1:$WORKBENCH_LOCAL_PORT/api/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' >/dev/null; then
  echo "隧道已建立但 API 未就绪，请检查云端 sidecar 日志：$WORKBENCH_REMOTE_SIDECAR_DIR/logs"
  exit 1
fi
ensure_watchdog_running
echo "就绪: http://127.0.0.1:$WORKBENCH_LOCAL_PORT/ （数据来自云端 SQLite，经 SSH 隧道；守护已启用）"
