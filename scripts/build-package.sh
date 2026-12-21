#!/usr/bin/env bash
# 生成本地可运行安装包到 dist/（不含凭据）
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
export JAVA_HOME="/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home"
export PATH="$JAVA_HOME/bin:$PATH"
VERSION="1.0.0"
STAMP="$(date +%Y%m%d)"
PKG_NAME="personal-workbench-${VERSION}-macos-${STAMP}"
OUT="$ROOT/dist/$PKG_NAME"

echo "==> 构建前端并入 Spring Boot static"
bash "$ROOT/scripts/build-frontend.sh"

echo "==> 构建后端 JAR"
(cd "$ROOT/backend" && mvn -q -s maven-settings.xml clean package -DskipTests)

echo "==> 构建 MCP / CLI"
for pkg in workbench-mcp workbench-cli; do
  (cd "$ROOT/packages/$pkg" && npm ci && npm run build)
done

echo "==> 组装 $OUT"
rm -rf "$OUT"
mkdir -p "$OUT/app" "$OUT/config" "$OUT/bin" "$OUT/scripts" "$OUT/node" "$OUT/data" "$OUT/uploads" "$OUT/logs" "$OUT/run"

cp "$ROOT/backend/target/personal-workbench-backend-1.0.0.jar" "$OUT/app/personal-workbench-backend.jar"
cp -R "$ROOT/scripts/package/templates/config/." "$OUT/config/"
cp -R "$ROOT/scripts/package/templates/bin/." "$OUT/bin/"
chmod +x "$OUT/bin/"*.sh

cp "$ROOT/scripts/cloud/remote-sidecar.sh" "$OUT/scripts/"
cp "$ROOT/scripts/cloud/backup-db.py" "$OUT/scripts/"
cp "$ROOT/scripts/cloud/sidecar-remote-ctl.sh" "$OUT/scripts/"
chmod +x "$OUT/scripts/remote-sidecar.sh" "$OUT/scripts/sidecar-remote-ctl.sh"

cp -R "$ROOT/packages/workbench-mcp/dist" "$OUT/node/workbench-mcp"
cp "$ROOT/packages/workbench-mcp/package.json" "$OUT/node/workbench-mcp/"
cp -R "$ROOT/packages/workbench-cli/dist" "$OUT/node/workbench-cli"
cp "$ROOT/packages/workbench-cli/package.json" "$OUT/node/workbench-cli/"
# 运行时依赖（生产安装需 npm ci --omit=dev，此处复制 node_modules 便于开箱 MCP/CLI）
for pkg in workbench-mcp workbench-cli; do
  (cd "$ROOT/packages/$pkg" && npm ci --omit=dev)
  cp -R "$ROOT/packages/$pkg/node_modules" "$OUT/node/$pkg/"
done

cp "$ROOT/scripts/package/templates/README.md" "$OUT/README.md"
echo "$VERSION" >"$OUT/VERSION"

ZIP="$ROOT/dist/${PKG_NAME}.zip"
rm -f "$ZIP"
(cd "$ROOT/dist" && zip -qr "$(basename "$ZIP")" "$(basename "$OUT")")

echo "==> 完成"
echo "目录: $OUT"
echo "ZIP:  $ZIP"