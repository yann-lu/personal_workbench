# Personal Workbench 本地安装包

本包提供两种入口：

1. **云端（默认推荐）**：本机 `bin/start-cloud.sh` 建立 SSH 隧道，浏览器访问 `http://127.0.0.1:19080/`，后端在腾讯云上以 **sidecar** 形式监听 `127.0.0.1:18080`，直接打开同机 SQLite（`/opt/personal-workbench/data/workbench.db`）。原 systemd 服务与公网 `:8080` **不受影响**。
2. **本地离线**：`bin/start-local.sh` 使用包内 JAR 与本机 `./data/workbench.db`（可自行放入快照或空库）。

凭据与 SSH 仅放在 `config/cloud.env`（从 `cloud.env.example` 复制），**不要**写入仓库。

## 快速开始（云端）

```bash
cp config/cloud.env.example config/cloud.env
# 编辑 WORKBENCH_SSH_HOST（建议配置 ~/.ssh/config 别名）
./bin/start-cloud.sh
open http://127.0.0.1:19080/
./bin/stop.sh          # 仅关闭本机隧道，不停止云端 sidecar
```

## 快速开始（本地）

```bash
cp config/application-local.yml.example config/application-local.yml
# 可将备份的 workbench.db 放到 data/
./bin/start-local.sh
```

## MCP / CLI

```bash
export WORKBENCH_BASE_URL=http://127.0.0.1:19080
export WORKBENCH_API_TOKEN=wb_…   # 登录后在设置页创建，或 API 创建

node node/workbench-cli/dist/index.js issues search -q 关键词
node node/workbench-mcp/dist/index.js   # 按 IDE 文档配置 stdio
```

## 将正式服务切到新版（Owner 一步操作 + 回滚）

当前形态是 **sidecar + SSH 隧道**，不是最终公网形态。要替换旧 JAR 对外服务：

1. **切换**：在腾讯云将新版 JAR 部署到 `/opt/personal-workbench/app/app.jar`（与 `scripts/deploy.sh` 相同），`systemctl restart personal-workbench`。确认 `:8080` 健康后，可停止 sidecar：`ssh … 'sudo -u workbench bash /opt/personal-workbench/sidecar/sidecar-ctl.sh stop'`。
2. **回滚**：用 `backups/` 下切换前的 `workbench-*.db` 快照（如有数据争议）并恢复文件后，把旧 JAR 放回 `app/app.jar` 再 `systemctl restart personal-workbench`。本机包仍可用 `start-local.sh` + 本地 `data/` 只读/离线应急。

## 云端 sidecar 约定（A 方案）

- 启动前对正式库做 SQLite online backup，校验行数；路径：`/opt/personal-workbench/backups/workbench-*.db`
- 仅增量 `CREATE TABLE IF NOT EXISTS` / 幂等补列；不改动旧服务依赖的表数据
- sidecar：`127.0.0.1:18080`，目录 `/opt/personal-workbench/sidecar`，用户 `workbench`，`reminder.enabled=false`，**不**注册 systemd/cron
- 写入验收在隔离库 `/opt/personal-workbench/sidecar/isolated/workbench-isolated.db` 上执行

## 桌面壳（Electron）

桌面壳 **仅接受 HTTPS**，且 `cloudUrl` 与 `trustedOrigin` 必须指向同一固定来源（见仓库 `desktop/security.js`）。浏览器直连 `http://127.0.0.1:19080` 无法满足该策略，因此本包提供 **本机 HTTPS 反向代理**（Caddy + mkcert），转发到 SSH 隧道端口，不改云端正式服务。

### 一键启动

```bash
cp config/cloud.env.example config/cloud.env    # 若尚未配置 SSH
cp config/desktop.env.example config/desktop.env  # 可选：改 HTTPS 主机/端口或 .app 路径
brew install mkcert                             # 首次需安装；Caddy 可用 ServBay 自带或 brew install caddy
./bin/start-desktop.sh
```

脚本会依次：拉起 `start-cloud.sh` 隧道 → `setup-desktop-https.sh` 签发/复用证书并生成 Caddyfile → 在 `https://127.0.0.1:18443/`（默认）提供静态前端，并将业务 `/api/*`、`/uploads/*` 反向代理到 `127.0.0.1:19080`，同时保留 `/__tracebot/*` → `127.0.0.1:8090` 同源代理与学习/管家精确本机路由 → 把 `cloudUrl` / `trustedOrigin` 写入 `~/.workbench-desktop.json` → 打开 **Personal Workbench**。

默认 HTTPS 来源：`https://127.0.0.1:18443/`（端口 **18443**，避开 5173 / 8080 / 19080）。若改用 `workbench.local`，请在 `/etc/hosts` 增加 `127.0.0.1 workbench.local` 并修改 `config/desktop.env` 中的 `WORKBENCH_HTTPS_HOST`。

### 证书与信任（Owner 首次必做）

1. 运行 `./bin/setup-desktop-https.sh` 或 `./bin/start-desktop.sh` 时会执行 **`mkcert -install`**。
2. macOS 可能弹出钥匙串对话框：选择 **mkcert** 根证书 → **始终信任**。原因：Electron 使用系统证书链校验 HTTPS，未信任的本地 CA 会导致壳内白屏或「证书无效」。
3. 证书文件位置：`config/desktop-https/certs/workbench.pem`（公钥）与 `workbench-key.pem`（私钥，仅本机）；mkcert 根 CA：`$(mkcert -CAROOT)/rootCA.pem`。
4. 若 curl 对 HTTPS 入口报证书错误，先完成上述信任，或重新运行 `mkcert -install`。

### 桌面配置

| 项 | 位置 |
| --- | --- |
| `cloudUrl` / `trustedOrigin` | `~/.workbench-desktop.json`（由 `start-desktop.sh` 写入，须完全一致且以 `/` 结尾） |
| HTTPS 主机/端口 | `config/desktop.env` |
| Caddy 日志 | `logs/caddy-desktop.log` |
| 桌面 .app 路径 | `config/desktop.env` 的 `WORKBENCH_DESKTOP_APP`，或仓库 `desktop/dist/mac-arm64/Personal Workbench.app` |

关闭隧道与 HTTPS 代理：`./bin/stop.sh`（同时卸载守护 LaunchAgent，不停止云端 sidecar）。

### 自动恢复与守护

`start-cloud.sh` / `start-desktop.sh` 会安装并加载用户级 LaunchAgent
`~/Library/LaunchAgents/com.luyan.personal-workbench.entry.plist`，运行 `bin/watchdog.sh`
（每 5 秒健康检查，日志在 `logs/watchdog.log`）：

- **SSH 隧道**：使用 `ServerAliveInterval=15`、`ServerAliveCountMax=3`、`TCPKeepAlive=yes` 保活；
  Wi-Fi 切换、休眠唤醒或网络中断导致隧道退出/假死时，自动清理旧连接并重连。
- **云端 sidecar**：隧道连通但 API 不可用时，自动通过 SSH 执行 `sidecar-ctl.sh start`（不重复备份/上传）；
  sidecar 脚本会按“进程存活 + API 健康”判断，残留 pid 会被清理并重启。
- **Caddy**：监听端口或 HTTPS 探测失效时自动重新拉起；上游短暂断开时 Caddy 保持运行，
  隧道恢复后自动重新转发，无需重启。
- 守护进程本身由 launchd `KeepAlive` 托管，登录后自动启动；`./bin/stop.sh` 会卸载它。

### 桌面故障排查

| 现象 | 处理 |
| --- | --- |
| 壳内提示「未配置 cloudUrl / trustedOrigin」 | 运行 `./bin/start-desktop.sh`；或手动将二者设为同一 `https://…/` |
| 证书 / 白屏 / 无法加载 | `mkcert -install` 并信任根证书；检查 `logs/caddy-desktop.log` |
| 壳内显示“正在连接工作台” | 本机入口暂时不可用，壳会自动每 2 秒探测并在恢复后进入；检查 `logs/watchdog.log` 与 `logs/ssh-tunnel.log` |
| API 401 / 登录失败 | 隧道是否正常：`curl http://127.0.0.1:19080/api/auth/login` |
| 本地桥接 IPC 报错 | 确认页面 URL 与 `trustedOrigin` 同源；非主框架或未配置来源会被拒绝（设计如此） |

## 故障

- SSH 断开 / 网络切换 / 休眠唤醒：守护会自动重连；查看 `logs/watchdog.log`、`logs/ssh-tunnel.log`；仍异常时重新运行 `start-cloud.sh` 或 `start-desktop.sh`
- 云端 API 失败：守护会尝试拉起 sidecar；仍失败时 SSH 登录查看 `/opt/personal-workbench/sidecar/logs/sidecar.log`
- 显式使用本地数据：不要用 `start-cloud.sh`，改用 `start-local.sh`
