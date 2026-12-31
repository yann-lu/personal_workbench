#!/usr/bin/env bash
# 生成本机信任的 HTTPS 证书与 Caddy 配置（供桌面壳使用）
set -euo pipefail
# shellcheck disable=SC1091
source "$(cd "$(dirname "$0")" && pwd)/lib.sh"
ensure_run_dir
load_desktop_env

CERT_DIR="$PKG_ROOT/config/desktop-https/certs"
CERT_FILE="$CERT_DIR/workbench.pem"
KEY_FILE="$CERT_DIR/workbench-key.pem"
mkdir -p "$CERT_DIR"

MKCERT="$(resolve_mkcert)"
CADDY="$(resolve_caddy)"

# JAVA_HOME=/opt/homebrew/opt/openjdk 这类前缀目录会让 mkcert 调 keytool 时报
# "Keystore file does not exist:"，因此显式给 mkcert 一个可用的 JAVA_HOME，否则临时清空。
MKCERT_ENV=(env -u JAVA_HOME)
if KEYTOOL_JAVA_HOME="$(resolve_keytool_java_home)"; then
  echo ">> mkcert 使用 JAVA_HOME=${KEYTOOL_JAVA_HOME}（keytool 可写 Java 信任库）"
  MKCERT_ENV=(env JAVA_HOME="${KEYTOOL_JAVA_HOME}")
fi

if [[ ! -s "$CERT_FILE" || ! -s "$KEY_FILE" ]]; then
  rm -f "$CERT_FILE" "$KEY_FILE"
  echo ">> 安装 mkcert 本地 CA（首次可能弹出钥匙串「始终信任」，用于消除 Electron/浏览器证书错误）"
  if ! "${MKCERT_ENV[@]}" "$MKCERT" -install; then
    echo "WARN: mkcert -install 未成功；可稍后手动运行，或将 $( "${MKCERT_ENV[@]}" "$MKCERT" -CAROOT )/rootCA.pem 加入钥匙串并设为始终信任。" >&2
  fi
  SAN=( "$WORKBENCH_HTTPS_HOST" localhost 127.0.0.1 )
  if [[ "$WORKBENCH_HTTPS_HOST" != "127.0.0.1" && "$WORKBENCH_HTTPS_HOST" != "localhost" ]]; then
    SAN+=( 127.0.0.1 )
  fi
  echo ">> 签发证书：${SAN[*]}"
  if ! "${MKCERT_ENV[@]}" "$MKCERT" -cert-file "$CERT_FILE" -key-file "$KEY_FILE" "${SAN[@]}"; then
    die "签发证书失败（${CERT_DIR}）。若为 JAVA_HOME/keytool 问题，可尝试：JAVA_HOME= $0"
  fi
fi

if [[ ! -s "$CERT_FILE" || ! -s "$KEY_FILE" ]]; then
  die "证书文件缺失或为空：${CERT_FILE} / ${KEY_FILE}，未生成 Caddyfile"
fi
chmod 600 "$KEY_FILE" 2>/dev/null || true

STATIC_ROOT="${WORKBENCH_STATIC_ROOT:-}"
if [[ -z "$STATIC_ROOT" ]]; then
  REPO_ROOT="$(cd "$PKG_ROOT/../.." 2>/dev/null && pwd || true)"
  if [[ -n "$REPO_ROOT" && -d "$REPO_ROOT/frontend/dist" ]]; then
    STATIC_ROOT="$REPO_ROOT/frontend/dist"
  else
    STATIC_ROOT="$PKG_ROOT/web"
  fi
fi

CF="$PKG_ROOT/config/desktop-https/Caddyfile"
cat >"$CF" <<EOF
{
	admin off
}

https://${WORKBENCH_HTTPS_HOST}:${WORKBENCH_HTTPS_PORT} {
	tls ${CERT_DIR}/workbench.pem ${CERT_DIR}/workbench-key.pem
	handle_path /__tracebot/* {
		reverse_proxy 127.0.0.1:8090 {
			flush_interval -1
		}
	}
	handle /api/learning-plans/status {
		reverse_proxy 127.0.0.1:19443
	}
	handle /api/learning-plans/generate {
		reverse_proxy 127.0.0.1:19443
	}
	handle /api/steward/* {
		reverse_proxy 127.0.0.1:19444
	}
	handle /api/* {
		reverse_proxy 127.0.0.1:${WORKBENCH_LOCAL_PORT:-19080}
	}
	handle /uploads/* {
		reverse_proxy 127.0.0.1:${WORKBENCH_LOCAL_PORT:-19080}
	}
	handle {
		root * ${STATIC_ROOT}
		try_files {path} /index.html
		file_server
	}
}
EOF

if ! "$CADDY" validate --config "$CF" >/dev/null 2>&1; then
  die "Caddyfile 校验失败：${CF}（证书：${CERT_FILE}）"
fi
echo "HTTPS 配置就绪：${WORKBENCH_HTTPS_ORIGIN}（静态 ${STATIC_ROOT}；API -> 127.0.0.1:${WORKBENCH_LOCAL_PORT:-19080}；本机能力 -> 8090/19443/19444）"
echo "Caddyfile: $CF"
