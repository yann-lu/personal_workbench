#!/usr/bin/env bash
# 一键部署/更新到腾讯云服务器
# 用法:
#   ./scripts/deploy.sh          同时更新前后端
#   ./scripts/deploy.sh backend  只更新后端
#   ./scripts/deploy.sh frontend 只更新前端
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
TARGET="${1:-all}"
HOST="root@101.34.207.232"
export JAVA_HOME="/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home"

build_backend() {
  echo "==> 打包后端"
  cd "$ROOT/backend"
  "$JAVA_HOME/bin/java" -version >/dev/null 2>&1 || true
  mvn -q -s maven-settings.xml clean package -DskipTests
}

build_frontend() {
  echo "==> 打包前端"
  cd "$ROOT/frontend"
  npm run build
}

push_backend() {
  echo "==> 上传后端并重启服务"
  rsync -az "$ROOT/backend/target/personal-workbench-backend-1.0.0.jar" \
    "$HOST:/opt/personal-workbench/app/app.jar"
  ssh "$HOST" 'chown workbench:workbench /opt/personal-workbench/app/app.jar && systemctl restart personal-workbench'
}

push_frontend() {
  echo "==> 上传前端静态文件"
  rsync -az --delete "$ROOT/frontend/dist/" "$HOST:/opt/personal-workbench/web/"
  ssh "$HOST" 'chown -R workbench:workbench /opt/personal-workbench/web'
}

case "$TARGET" in
  backend)
    build_backend; push_backend
    ;;
  frontend)
    build_frontend; push_frontend
    ;;
  all)
    build_backend; build_frontend; push_backend; push_frontend
    ;;
  *)
    echo "未知参数: $TARGET (可选: backend | frontend | all)" >&2
    exit 1
    ;;
esac

echo "==> 等待后端就绪"
sleep 8
ssh "$HOST" 'systemctl is-active personal-workbench'
echo "==> 部署完成: http://101.34.207.232/"
