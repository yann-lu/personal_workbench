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
  [[ -f "$f" ]] || die "缺少 ${f}：请从 config/cloud.env.example 复制并填写 SSH 信息。"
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

resolve_mkcert() {
  if [[ -n "${WORKBENCH_MKCERT_BIN:-}" && -x "${WORKBENCH_MKCERT_BIN}" ]]; then
    echo "$WORKBENCH_MKCERT_BIN"
    return
  fi
  command -v mkcert >/dev/null 2>&1 || die "未找到 mkcert。请执行：brew install mkcert"
  command -v mkcert
}

# mkcert 会调用 keytool 读写 Java 信任库，且按 "$JAVA_HOME/lib/security/cacerts" 拼路径。
# Homebrew 的 /opt/homebrew/opt/openjdk 只是前缀目录（真正的 Home 在 libexec/.../Contents/Home），
# 用它当 JAVA_HOME 时 keystore 路径为空，keytool 报 "Keystore file does not exist:"。
java_home_for_keytool() {
  local home="${1:-}"
  [[ -n "$home" && -x "$home/bin/keytool" && -f "$home/lib/security/cacerts" ]]
}

resolve_keytool_java_home() {
  local candidate
  if java_home_for_keytool "${JAVA_HOME:-}"; then
    echo "$JAVA_HOME"
    return 0
  fi
  if [[ -x /usr/libexec/java_home ]]; then
    candidate="$(/usr/libexec/java_home -v 17 2>/dev/null || true)"
    if java_home_for_keytool "$candidate"; then
      echo "$candidate"
      return 0
    fi
  fi
  for candidate in \
    "/opt/homebrew/opt/openjdk/libexec/openjdk.jdk/Contents/Home" \
    "/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home"; do
    if java_home_for_keytool "$candidate"; then
      echo "$candidate"
      return 0
    fi
  done
  return 1
}

port_listening() {
  lsof -nP -iTCP:"$1" -sTCP:LISTEN >/dev/null 2>&1
}

pid_on_port() {
  lsof -nP -tiTCP:"$1" -sTCP:LISTEN 2>/dev/null | head -n 1 || true
}

wait_port() {
  local port="$1" tries="${2:-20}" i
  for ((i = 1; i <= tries; i++)); do
    port_listening "$port" && return 0
    sleep 0.5
  done
  return 1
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

# 更新 ~/.workbench-desktop.json 的 cloudUrl/trustedOrigin，保留其余字段。
# 优先用 node；非交互 shell（如新开终端未加载 nvm）里没有 node 时退回系统 python3。
write_desktop_config() {
  local origin="$1" file="$HOME/.workbench-desktop.json"
  if command -v node >/dev/null 2>&1; then
    node - "$origin" "$file" <<'NODE'
const fs = require('node:fs')
const [origin, file] = process.argv.slice(2)
let cfg = {}
try { cfg = JSON.parse(fs.readFileSync(file, 'utf8')) } catch {}
cfg.cloudUrl = origin
cfg.trustedOrigin = origin
fs.writeFileSync(file, `${JSON.stringify(cfg, null, 2)}\n`, 'utf8')
console.log(`已更新 ${file}`)
NODE
    return
  fi
  if command -v python3 >/dev/null 2>&1; then
    python3 - "$origin" "$file" <<'PY'
import json, sys
origin, file = sys.argv[1], sys.argv[2]
cfg = {}
try:
    with open(file, encoding='utf-8') as fh:
        cfg = json.load(fh)
except Exception:
    pass
cfg['cloudUrl'] = origin
cfg['trustedOrigin'] = origin
with open(file, 'w', encoding='utf-8') as fh:
    json.dump(cfg, fh, indent=2, ensure_ascii=False)
    fh.write('\n')
print(f'已更新 {file}')
PY
    return
  fi
  die "需要 node 或 python3 写入 ${file}"
}

# ---------- 本机入口守护（SSH 隧道 / Caddy / LaunchAgent） ----------

watchdog_pid_file() { echo "$PKG_ROOT/run/watchdog.pid"; }
LAUNCH_AGENT_LABEL="com.luyan.personal-workbench.entry"
launch_agent_plist() { echo "$HOME/Library/LaunchAgents/${LAUNCH_AGENT_LABEL}.plist"; }

log_ts() { printf '%s %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*"; }

tunnel_api_ok() {
  curl -sf -m 5 "http://127.0.0.1:${WORKBENCH_LOCAL_PORT}/api/auth/login" \
    -H 'Content-Type: application/json' \
    -d '{"username":"admin","password":"admin123"}' >/dev/null 2>&1
}

https_reachable() {
  local code
  code="$(curl -sk -m 5 -o /dev/null -w '%{http_code}' "https://127.0.0.1:${WORKBENCH_HTTPS_PORT}/" 2>/dev/null || true)"
  [[ -n "$code" && "$code" != "000" ]]
}

# 杀掉监听端口的进程；仅当命令包含指定关键字时执行，避免误杀
kill_port_owner() {
  local port="$1" pattern="$2" owner cmd
  owner="$(pid_on_port "$port")"
  [[ -n "$owner" ]] || return 0
  cmd="$(ps -p "$owner" -o command= 2>/dev/null || true)"
  if [[ -z "$pattern" || "$cmd" == *"$pattern"* ]]; then
    kill "$owner" 2>/dev/null || true
    for _ in 1 2 3 4 5 6; do
      kill -0 "$owner" 2>/dev/null || break
      sleep 0.2
    done
    kill -9 "$owner" 2>/dev/null || true
  fi
}

stop_tunnel() {
  local f pid
  f="$(tunnel_pid_file)"
  if [[ -f "$f" ]]; then
    pid="$(cat "$f" 2>/dev/null || true)"
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
    fi
    rm -f "$f"
  fi
  kill_port_owner "$WORKBENCH_LOCAL_PORT" "ssh"
}

# 启动一条带保活的 SSH 隧道；仅负责拉起，不做云端同步
start_tunnel_process() {
  local f pid
  f="$(tunnel_pid_file)"
  mkdir -p "$PKG_ROOT/run" "$PKG_ROOT/logs"
  log_ts ">> 启动 SSH 隧道 127.0.0.1:${WORKBENCH_LOCAL_PORT} -> ${WORKBENCH_SSH_HOST}:${WORKBENCH_REMOTE_SIDECAR_PORT}" >>"$PKG_ROOT/logs/ssh-tunnel.log"
  nohup ssh -N -o BatchMode=yes -o ExitOnForwardFailure=yes \
    -o ServerAliveInterval=15 -o ServerAliveCountMax=3 \
    -o TCPKeepAlive=yes -o ConnectTimeout=10 \
    -L "127.0.0.1:${WORKBENCH_LOCAL_PORT}:127.0.0.1:${WORKBENCH_REMOTE_SIDECAR_PORT}" \
    "$WORKBENCH_SSH_HOST" >>"$PKG_ROOT/logs/ssh-tunnel.log" 2>&1 </dev/null &
  pid=$!
  echo "$pid" >"$f"
  disown 2>/dev/null || true
  wait_port "$WORKBENCH_LOCAL_PORT" 40
}

stop_caddy() {
  local f pid
  f="$(caddy_pid_file)"
  if [[ -f "$f" ]]; then
    pid="$(cat "$f" 2>/dev/null || true)"
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
    fi
    rm -f "$f"
  fi
  kill_port_owner "$WORKBENCH_HTTPS_PORT" "caddy"
}

# 确保 Caddy 存活；只检查进程/监听，不要求上游 200（上游由隧道守护负责）
ensure_caddy_running() {
  local cf cpidf pid existing
  cf="$PKG_ROOT/config/desktop-https/Caddyfile"
  cpidf="$(caddy_pid_file)"
  if port_listening "$WORKBENCH_HTTPS_PORT" && https_reachable; then
    existing="$(pid_on_port "$WORKBENCH_HTTPS_PORT")"
    [[ -n "$existing" ]] && echo "$existing" >"$cpidf"
    return 0
  fi
  if [[ -f "$cpidf" ]]; then
    pid="$(cat "$cpidf" 2>/dev/null || true)"
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
    fi
    rm -f "$cpidf"
  fi
  kill_port_owner "$WORKBENCH_HTTPS_PORT" "caddy"
  [[ -f "$cf" ]] || die "缺少 ${cf}：请先运行 bin/setup-desktop-https.sh"
  local caddy
  caddy="$(resolve_caddy)"
  log_ts ">> 启动 Caddy：${WORKBENCH_HTTPS_ORIGIN} -> 127.0.0.1:${WORKBENCH_LOCAL_PORT}" >>"$PKG_ROOT/logs/caddy-desktop.log"
  (
    cd "$PKG_ROOT/config/desktop-https"
    nohup "$caddy" run --config "$cf" >>"$PKG_ROOT/logs/caddy-desktop.log" 2>&1 </dev/null &
    echo $! >"$cpidf"
  )
  disown 2>/dev/null || true
  wait_port "$WORKBENCH_HTTPS_PORT" 40 || die "Caddy 未监听 ${WORKBENCH_HTTPS_PORT}。查看 $PKG_ROOT/logs/caddy-desktop.log"
}

# 通过已有 SSH 连接尝试拉起云端 sidecar（不备份、不上传）
ensure_remote_sidecar_running() {
  ssh -o BatchMode=yes -o ConnectTimeout=8 "$WORKBENCH_SSH_HOST" \
    "sudo -u workbench env WORKBENCH_REMOTE_ROOT='${WORKBENCH_REMOTE_ROOT}' WORKBENCH_REMOTE_SIDECAR_DIR='${WORKBENCH_REMOTE_SIDECAR_DIR}' WORKBENCH_REMOTE_SIDECAR_PORT='${WORKBENCH_REMOTE_SIDECAR_PORT}' bash '${WORKBENCH_REMOTE_SIDECAR_DIR}/sidecar-ctl.sh' start" \
    >>"$PKG_ROOT/logs/watchdog.log" 2>&1
}

write_launchagent_plist() {
  local plist tmp
  plist="$(launch_agent_plist)"
  mkdir -p "$(dirname "$plist")" "$PKG_ROOT/logs"
  tmp="$(mktemp "${TMPDIR:-/tmp}/wb-plist.XXXXXX")"
  cat >"$tmp" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>Label</key>
  <string>${LAUNCH_AGENT_LABEL}</string>
  <key>ProgramArguments</key>
  <array>
    <string>/bin/bash</string>
    <string>${PKG_ROOT}/bin/watchdog.sh</string>
  </array>
  <key>WorkingDirectory</key>
  <string>${PKG_ROOT}</string>
  <key>RunAtLoad</key>
  <true/>
  <key>KeepAlive</key>
  <true/>
  <key>ThrottleInterval</key>
  <integer>10</integer>
  <key>StandardOutPath</key>
  <string>${PKG_ROOT}/logs/watchdog.log</string>
  <key>StandardErrorPath</key>
  <string>${PKG_ROOT}/logs/watchdog.log</string>
  <key>EnvironmentVariables</key>
  <dict>
    <key>PATH</key>
    <string>/usr/bin:/bin:/usr/sbin:/sbin:/opt/homebrew/bin:/usr/local/bin</string>
    <key>HOME</key>
    <string>${HOME}</string>
  </dict>
</dict>
</plist>
PLIST
  if [[ -f "$plist" ]] && cmp -s "$tmp" "$plist"; then
    rm -f "$tmp"
  else
    mv "$tmp" "$plist"
  fi
}

ensure_watchdog_running() {
  local plist uid
  plist="$(launch_agent_plist)"
  uid="$(id -u)"
  write_launchagent_plist
  if launchctl print "gui/${uid}/${LAUNCH_AGENT_LABEL}" >/dev/null 2>&1; then
    return 0
  fi
  if launchctl bootstrap "gui/${uid}" "$plist" >/dev/null 2>&1 \
    || launchctl load -w "$plist" >/dev/null 2>&1; then
    log_ts ">> LaunchAgent 守护已启动 (${LAUNCH_AGENT_LABEL})"
    return 0
  fi
  # launchctl 不可用时退回 nohup 守护
  local wf wpid
  wf="$(watchdog_pid_file)"
  if [[ -f "$wf" ]] && kill -0 "$(cat "$wf" 2>/dev/null || true)" 2>/dev/null; then
    return 0
  fi
  nohup /bin/bash "$PKG_ROOT/bin/watchdog.sh" >>"$PKG_ROOT/logs/watchdog.log" 2>&1 </dev/null &
  wpid=$!
  echo "$wpid" >"$wf"
  disown 2>/dev/null || true
  log_ts ">> 守护进程已启动 (nohup pid=${wpid})"
}

stop_watchdog() {
  local plist uid wf pid
  plist="$(launch_agent_plist)"
  uid="$(id -u)"
  launchctl bootout "gui/${uid}/${LAUNCH_AGENT_LABEL}" >/dev/null 2>&1 || true
  launchctl bootout "gui/${uid}" "$plist" >/dev/null 2>&1 || true
  rm -f "$plist"
  wf="$(watchdog_pid_file)"
  if [[ -f "$wf" ]]; then
    pid="$(cat "$wf" 2>/dev/null || true)"
    if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
    fi
    rm -f "$wf"
  fi
}
