#!/usr/bin/env bash
set -euo pipefail

PKG_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
export PKG_ROOT

die() { echo "ERROR: $*" >&2; exit 1; }

resolve_java() {
  if [[ -n "${JAVA_HOME:-}" && -x "${JAVA_HOME}/bin/java" ]]; then
    echo "${JAVA_HOME}/bin/java"
    return
  fi
  if command -v java >/dev/null 2>&1; then
    command -v java
    return
  fi
  die "未找到 Java 17+。请安装 Corretto 17 并设置 JAVA_HOME，或把 java 加入 PATH。"
}

load_cloud_env() {
  local f="$PKG_ROOT/config/cloud.env"
  [[ -f "$f" ]] || die "缺少 $f：请从 config/cloud.env.example 复制并填写 SSH 信息。"
  # shellcheck disable=SC1090
  set -a; source "$f"; set +a
  : "${WORKBENCH_SSH_HOST:?}"
  : "${WORKBENCH_REMOTE_SIDECAR_PORT:=18080}"
  : "${WORKBENCH_LOCAL_PORT:=19080}"
  : "${WORKBENCH_REMOTE_ROOT:=/opt/personal-workbench}"
  : "${WORKBENCH_REMOTE_SIDECAR_DIR:=$WORKBENCH_REMOTE_ROOT/sidecar}"
}

tunnel_pid_file() { echo "$PKG_ROOT/run/ssh-tunnel.pid"; }
local_pid_file() { echo "$PKG_ROOT/run/local.jar.pid"; }
caddy_pid_file() { echo "$PKG_ROOT/run/caddy-desktop.pid"; }

load_desktop_env() {
  local f="$PKG_ROOT/config/desktop.env"
  if [[ -f "$f" ]]; then
    # shellcheck disable=SC1090
    set -a; source "$f"; set +a
  fi
  : "${WORKBENCH_HTTPS_HOST:=127.0.0.1}"
  : "${WORKBENCH_HTTPS_PORT:=18443}"
  : "${WORKBENCH_LOCAL_PORT:=19080}"
  export WORKBENCH_HTTPS_HOST WORKBENCH_HTTPS_PORT WORKBENCH_LOCAL_PORT
  WORKBENCH_HTTPS_ORIGIN="https://${WORKBENCH_HTTPS_HOST}:${WORKBENCH_HTTPS_PORT}/"
  export WORKBENCH_HTTPS_ORIGIN
}

resolve_caddy() {
  if [[ -n "${WORKBENCH_CADDY_BIN:-}" && -x "${WORKBENCH_CADDY_BIN}" ]]; then
    echo "$WORKBENCH_CADDY_BIN"
    return
  fi
  if [[ -x /Applications/ServBay/bin/caddy ]]; then
    echo /Applications/ServBay/bin/caddy
    return
  fi
  command -v caddy >/dev/null 2>&1 || die "未找到 caddy"
  command -v caddy
}

resolve_desktop_app() {
  if [[ -n "${WORKBENCH_DESKTOP_APP:-}" && -d "${WORKBENCH_DESKTOP_APP}" ]]; then
    echo "$WORKBENCH_DESKTOP_APP"
    return
  fi
  local candidate
  for candidate in \
    "$HOME/workspace/luyan_workspace/personal-workbench/desktop/dist/mac-arm64/Personal Workbench.app" \
    "$PKG_ROOT/desktop/Personal Workbench.app"; do
    if [[ -d "$candidate" ]]; then
      echo "$candidate"
      return
    fi
  done
  die "未找到 Personal Workbench.app。请在 config/desktop.env 设置 WORKBENCH_DESKTOP_APP。"
}

ensure_run_dir() { mkdir -p "$PKG_ROOT/run" "$PKG_ROOT/data" "$PKG_ROOT/uploads" "$PKG_ROOT/logs" "$PKG_ROOT/config/desktop-https/certs"; }