#!/usr/bin/env bash
# 本地离线：使用包内 JAR + 本机 SQLite（回退模式）
set -euo pipefail
# shellcheck disable=SC1091
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
ensure_run_dir

JAVA="$(resolve_java)"
JAR="$PKG_ROOT/app/personal-workbench-backend.jar"
[[ -f "$JAR" ]] || die "缺少 $JAR"

CFG="$PKG_ROOT/config/application-local.yml"
if [[ ! -f "$CFG" ]]; then
  if [[ -f "$PKG_ROOT/config/application-local.yml.example" ]]; then
    cp "$PKG_ROOT/config/application-local.yml.example" "$CFG"
    echo "已生成 ${CFG}，可按需修改。"
  fi
fi

PIDF="$(local_pid_file)"
if [[ -f "$PIDF" ]] && kill -0 "$(cat "$PIDF")" 2>/dev/null; then
  echo "本地实例已在运行 (pid=$(cat "$PIDF"))，http://127.0.0.1:${WORKBENCH_LOCAL_PORT:-19080}/"
  exit 0
fi

PORT="${WORKBENCH_LOCAL_PORT:-19080}"
echo ">> 启动本地工作台 127.0.0.1:$PORT"
nohup "$JAVA" -jar "$JAR" \
  --server.address=127.0.0.1 \
  --server.port="$PORT" \
  --spring.config.additional-location="optional:file:$PKG_ROOT/config/application-local.yml" \
  --workbench.reminder.enabled=false \
  >>"$PKG_ROOT/logs/local.log" 2>&1 &
echo $! >"$PIDF"
sleep 6
if curl -sf "http://127.0.0.1:$PORT/api/auth/login" \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"admin123"}' >/dev/null 2>&1; then
  echo "就绪: http://127.0.0.1:$PORT/"
else
  echo "启动可能未完成，请查看 $PKG_ROOT/logs/local.log"
  exit 1
fi
