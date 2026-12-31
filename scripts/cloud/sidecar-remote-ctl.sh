#!/usr/bin/env bash
# 在腾讯云上由 workbench 用户执行（sidecar-ctl.sh）
set -euo pipefail

: "${WORKBENCH_REMOTE_SIDECAR_DIR:?}"
: "${WORKBENCH_REMOTE_SIDECAR_PORT:=18080}"
: "${WORKBENCH_REMOTE_ROOT:=/opt/personal-workbench}"
DB_PATH="${WORKBENCH_DB_PATH:-$WORKBENCH_REMOTE_ROOT/data/workbench.db}"
UPLOADS="${WORKBENCH_UPLOADS_DIR:-$WORKBENCH_REMOTE_ROOT/uploads}"
JAR="$WORKBENCH_REMOTE_SIDECAR_DIR/app/app.jar"
PIDF="$WORKBENCH_REMOTE_SIDECAR_DIR/run/sidecar.pid"
LOG="$WORKBENCH_REMOTE_SIDECAR_DIR/logs/sidecar.log"

java_bin() {
  if command -v java >/dev/null 2>&1; then command -v java; return; fi
  echo "java" >&2; exit 1
}

health_ok() {
  curl -sf -m 5 "http://127.0.0.1:$WORKBENCH_REMOTE_SIDECAR_PORT/api/auth/login" \
    -H 'Content-Type: application/json' \
    -d '{"username":"admin","password":"admin123"}' >/dev/null 2>&1
}

is_up() {
  [[ -f "$PIDF" ]] && kill -0 "$(cat "$PIDF")" 2>/dev/null && health_ok
}

start() {
  if is_up; then echo "sidecar 已运行 pid=$(cat "$PIDF")"; return 0; fi
  if [[ -f "$PIDF" ]]; then
    old="$(cat "$PIDF" 2>/dev/null || true)"
    if [[ -n "$old" ]] && kill -0 "$old" 2>/dev/null; then
      kill "$old" 2>/dev/null || true
      sleep 1
      kill -9 "$old" 2>/dev/null || true
    fi
    rm -f "$PIDF"
  fi
  mkdir -p "$(dirname "$LOG")" "$(dirname "$PIDF")"
  nohup "$(java_bin)" -jar "$JAR" \
    --server.address=127.0.0.1 \
    --server.port="$WORKBENCH_REMOTE_SIDECAR_PORT" \
    --spring.datasource.url="jdbc:sqlite:$DB_PATH" \
    --workbench.upload-dir="$UPLOADS" \
    --workbench.reminder.enabled=false \
    >>"$LOG" 2>&1 &
  echo $! >"$PIDF"
  for i in 1 2 3 4 5 6 7 8 9 10; do
    if curl -sf "http://127.0.0.1:$WORKBENCH_REMOTE_SIDECAR_PORT/api/auth/login" \
      -H 'Content-Type: application/json' \
      -d '{"username":"admin","password":"admin123"}' >/dev/null; then
      echo "sidecar 就绪 127.0.0.1:$WORKBENCH_REMOTE_SIDECAR_PORT db=$DB_PATH"
      return 0
    fi
    sleep 2
  done
  echo "sidecar 启动超时，见 $LOG" >&2
  return 1
}

stop() {
  if [[ -f "$PIDF" ]] && kill -0 "$(cat "$PIDF" 2>/dev/null || true)" 2>/dev/null; then
    kill "$(cat "$PIDF")" && rm -f "$PIDF"; echo stopped
  else
    rm -f "$PIDF"; echo "未运行"
  fi
}

restart() { stop || true; start; }

case "${1:-}" in
  start) start ;;
  stop) stop ;;
  restart) restart ;;
  *) echo "用法: sidecar-ctl.sh start|stop|restart" >&2; exit 1 ;;
esac