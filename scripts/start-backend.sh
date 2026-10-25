#!/usr/bin/env bash
# 启动后端（默认需要先执行 build-frontend.sh 一体化部署；也可只跑后端做 API 开发）
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME="${JAVA_HOME:-/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home}"
cd "$ROOT/backend"

mkdir -p data uploads

if [ ! -d target ] || [ "${1:-}" = "--build" ]; then
  mvn -s maven-settings.xml -DskipTests package
fi

exec "$JAVA_HOME/bin/java" -jar target/personal-workbench-backend-1.0.0.jar
