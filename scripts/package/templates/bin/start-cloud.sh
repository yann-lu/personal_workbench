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

TPIDF="$(tunnel_pid_file)"
if [[ -f "$TPIDF" ]]; then
  old=$(cat "$TPIDF" || true)
  if [[ -n "$old" ]] && kill -0 "$old" 2>/dev/null && port_listening "$WORKBENCH_LOCAL_PORT"; then
    echo "SSH 隧道已在运行 (pid=$old)，http://127.0.0.1:$WORKBENCH_LOCAL_PORT/"
    exit 0
  fi
  # pid 文件残留或端口未监听：清理后重建
  if [[ -n "$old" ]]; then
    kill "$old" 2>/dev/null || true
  fi
  rm -f "$TPIDF"
fi

pid="$(pid_on_port "$WORKBENCH_LOCAL_PORT")"
if [[ -n "$pid" ]]; then
  echo "$pid" >"$TPIDF"
  echo "SSH 隧道端口 $WORKBENCH_LOCAL_PORT 已在监听 (pid=$pid)，跳过启动"
  exit 0
fi

echo ">> 建立 SSH 本地端口转发 $WORKBENCH_LOCAL_PORT -> 127.0.0.1:$WORKBENCH_REMOTE_SIDECAR_PORT"
# nohup + 重定向 stdio：父 shell 退出后 ssh 仍存活
nohup ssh -N -o ExitOnForwardFailure=yes -o ServerAliveInterval=30 \
  -L "127.0.0.1:${WORKBENCH_LOCAL_PORT}:127.0.0.1:${WORKBENCH_REMOTE_SIDECAR_PORT}" \
  "$WORKBENCH_SSH_HOST" >>"$PKG_ROOT/logs/ssh-tunnel.log" 2>&1 </dev/null &
echo $! >"$TPIDF"
disown 2>/dev/null || true

if ! wait_port "$WORKBENCH_LOCAL_PORT" 40; then
  echo "SSH 隧道端口 $WORKBENCH_LOCAL_PORT 未监听，请检查 $PKG_ROOT/logs/ssh-tunnel.log 与 SSH 连接" >&2
  exit 1
fi

if ! curl -sf "http://127.0.0.1:$WORKBENCH_LOCAL_PORT/api/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' >/dev/null; then
  echo "隧道已建立但 API 未就绪，请检查云端 sidecar 日志：$WORKBENCH_REMOTE_SIDECAR_DIR/logs"
  exit 1
fi
echo "就绪: http://127.0.0.1:$WORKBENCH_LOCAL_PORT/ （数据来自云端 SQLite，经 SSH 隧道）"
