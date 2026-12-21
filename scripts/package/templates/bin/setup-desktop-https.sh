#!/usr/bin/env bash
# 生成本机信任的 HTTPS 证书与 Caddy 配置（供桌面壳使用）
set -euo pipefail
# shellcheck disable=SC1091
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
ensure_run_dir
load_desktop_env

CERT_DIR="$PKG_ROOT/config/desktop-https/certs"
mkdir -p "$CERT_DIR"

resolve_mkcert() {
  if [[ -n "${WORKBENCH_MKCERT_BIN:-}" && -x "${WORKBENCH_MKCERT_BIN}" ]]; then
    echo "$WORKBENCH_MKCERT_BIN"
    return
  fi
  command -v mkcert >/dev/null 2>&1 || die "未找到 mkcert。请执行：brew install mkcert"
  command -v mkcert
}

MKCERT="$(resolve_mkcert)"
CADDY="$(resolve_caddy)"

if [[ ! -f "$CERT_DIR/workbench.pem" || ! -f "$CERT_DIR/workbench-key.pem" ]]; then
  echo ">> 安装 mkcert 本地 CA（首次可能弹出钥匙串「始终信任」，用于消除 Electron/浏览器证书错误）"
  if ! "$MKCERT" -install; then
    echo "WARN: mkcert -install 未成功；可稍后手动运行，或将 $( "$MKCERT" -CAROOT )/rootCA.pem 加入钥匙串并设为始终信任。"
  fi
  SAN=( "$WORKBENCH_HTTPS_HOST" localhost 127.0.0.1 )
  if [[ "$WORKBENCH_HTTPS_HOST" != "127.0.0.1" && "$WORKBENCH_HTTPS_HOST" != "localhost" ]]; then
    SAN+=( 127.0.0.1 )
  fi
  echo ">> 签发证书：${SAN[*]}"
  "$MKCERT" -cert-file "$CERT_DIR/workbench.pem" -key-file "$CERT_DIR/workbench-key.pem" "${SAN[@]}"
fi

CF="$PKG_ROOT/config/desktop-https/Caddyfile"
cat >"$CF" <<EOF
{
	admin off
}

https://${WORKBENCH_HTTPS_HOST}:${WORKBENCH_HTTPS_PORT} {
	tls ${CERT_DIR}/workbench.pem ${CERT_DIR}/workbench-key.pem
	reverse_proxy 127.0.0.1:${WORKBENCH_LOCAL_PORT:-19080}
}
EOF

"$CADDY" validate --config "$CF" >/dev/null 2>&1
echo "HTTPS 配置就绪：${WORKBENCH_HTTPS_ORIGIN} -> http://127.0.0.1:${WORKBENCH_LOCAL_PORT:-19080}/"
echo "Caddyfile: $CF"