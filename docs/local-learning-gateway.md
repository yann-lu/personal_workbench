# 本机 Magpie 学习网关与助手自动恢复（2026-12-31）

## 目的与状态

- 本文记录 Mac 既有受信入口 `https://127.0.0.1:18443/` 的本机热修复。**V6 后记（2026-12-31 15:31 CST）**：腾讯云正式环境已发布 V6（JAR `6c50f6e8...`、前端入口 `3f566810...`），公网 `/steward` 与云端管家已上线；本文所述 18443 本机学习网关（19443、固定 Magpie）与管家本机网关（19444）分流、19080 隧道及真实 8090 排查助手仍保持有效且通过只读回归。云端学习模型仍为 `configured=false`，公网学习计划仍可手动创建；云端与 18443 业务数据均走同一腾讯云正式库。
- 两个目标：学习页的配置状态/生成预览使用真实本机 Magpie，但计划列表、保存、完成/撤销与删除仍由腾讯云正式 API 持久化；排查助手在旧浏览器配置 `http://127.0.0.1:19390` 不可达时，自动恢复到可达的默认 `http://127.0.0.1:8090` 并持久化，无需清除用户浏览器数据。

## 当前路由与组件

- 本机 Caddy：`dist/personal-workbench-1.0.0-macos-20261221/config/desktop-https/Caddyfile`，由既有 LaunchAgent `com.luyan.personal-workbench.entry` 的 watchdog 守护，仅监听 `127.0.0.1:18443`。
- Caddy 精确路由：
  - `/api/learning-plans/status` → `127.0.0.1:19443`（本机学习网关）
  - `/api/learning-plans/generate` → `127.0.0.1:19443`（本机学习网关）
  - `/api/steward/*` → `127.0.0.1:19444`（后续新增的本机工作台管家网关，见 [`local-steward.md`](local-steward.md)）
  - `/api/*`、`/uploads/*` → `127.0.0.1:19080`（既有 SSH 隧道到腾讯云 V6 sidecar）
  - 其余静态与 SPA 路由 → 本机 `frontend/dist`（入口哈希 `3f566810...`，现与云端 V6 公网静态一致）
- 学习网关代码：`scripts/local/learning-gateway.mjs`（Node 22，零第三方依赖），仅监听 `127.0.0.1:19443`。
- 学习网关 LaunchAgent：`~/Library/LaunchAgents/com.luyan.personal-workbench.local-learning.plist`（`RunAtLoad`、`KeepAlive`），用绝对 Node 22 路径启动，日志在 `~/Library/Application Support/Personal Workbench Local/logs/learning-gateway.log`，只记录启动/错误类型，不记录请求正文、令牌或模型输出。
- 私有配置：`~/Library/Application Support/Personal Workbench Local/magpie.json`，目录 `0700`、文件 `0600`，只含 Magpie 标准 Bearer 值；不在仓库、前端、文档、日志或环境变量中。
- 固定上游：`POST http://127.0.0.1:3425/v1/chat/completions`，模型 `opendesign/deepseek-v4.1-flash-1214`，超时 60 秒；没有可配置的上游 URL、模型参数或任意代理路径。

## 安全边界

- 学习网关只接受来自 `127.0.0.1` 的连接，并要求 Caddy 注入的 `X-Forwarded-Proto: https`、`X-Forwarded-Host: 127.0.0.1:18443`，同时校验 `Origin` 或 `Referer` 为 `https://127.0.0.1:18443/`；带 `Sec-Fetch-Site` 时只允许 `same-origin`。绕过 Caddy 直连 `19443` 返回 403。
- 两个接口都要求工作台 Bearer JWT，并只把该 Authorization 发往既有云端 sidecar `http://127.0.0.1:19080/api/auth/me` 校验登录；**不向 Magpie 转发登录 Cookie、登录令牌或工作台数据**，只把 `goal/base/dailyMinutes` 白名单字段整理成学习提示发给模型。
- 请求体上限 16 KB，拒绝未知字段和非法类型/长度；无 CORS 放行头；不记录请求正文、提示、模型回复、令牌或配置值。模型或鉴权失败返回中文错误并保留用户输入；生成只返回预览，不写数据库。
- 学习计划列表/保存/完成/撤销/删除仍由云端接口处理，鉴权与持久化不变；公网 HTTP 入口不经过本机网关，仍显示模型未配置。
- 排查助手自动回退只针对“自定义回环根地址 + 网络错误/超时”；HTTP 401/403 等业务错误不回退。回退只在默认 8090 实际可达时持久化，两个地址都失败则保留原配置并显示离线。

## 操作与回滚

查看与重启本机学习网关（只操作本任务已核实的 LaunchAgent，不按端口杀进程）：

```bash
launchctl print gui/$(id -u)/com.luyan.personal-workbench.local-learning
lsof -nP -iTCP:19443 -sTCP:LISTEN
launchctl kickstart -k gui/$(id -u)/com.luyan.personal-workbench.local-learning
```

查看与重启 18443 Caddy（先核对进程命令行归属；既有 watchdog 会自动拉起当前 Caddyfile）：

```bash
PID=$(lsof -nP -iTCP:18443 -sTCP:LISTEN -t | head -1)
ps -p "$PID" -o command=
```

回滚本机学习接入：

1. 恢复 `Caddyfile` 为原单条 `reverse_proxy 127.0.0.1:19080`（或由包内 `bin/setup-desktop-https.sh` 重新生成，但该脚本会覆盖当前路由）；只重启归属明确的 Caddy，watchdog 会用当前文件拉起。
2. 停用并移除本机 LaunchAgent：`launchctl bootout gui/$(id -u)/com.luyan.personal-workbench.local-learning`，将 plist 与 `~/Library/Application Support/Personal Workbench Local/magpie.json` 移出或删除；不再运行 Node 网关。
3. 本机网关停用后 18443 的 `/api/learning-plans/status` 回到云端未配置状态；助手前端若恢复由云端静态承载，旧 `19390` 只能通过连接设置手动改回 8090。云端无需回滚。

本次实施前备份在 `/tmp/pwb-local-magpie-backup-20261231-103533`（含原 Caddyfile、前端改动文件、PROJECT/README）；临时目录不作为长期备份，长期回滚以本文步骤与仓库版本为准。

## 验证记录

- 前端：`npm test` 13 项通过，`npm run build` 通过；学习网关：`node --test scripts/local/learning-gateway.test.mjs` 11 项通过。
- 助手（真实 18443 + 真实本机 8090，只读）：隔离浏览器注入旧 V3 `http://127.0.0.1:19390/tracebot/` 后，进入 `/assistant` 自动恢复并持久化 `http://127.0.0.1:8090`，输入框启用，同页加载 20 条历史会话列表，刷新/切工作返回仍在线；无新标签页。用浏览器请求拦截模拟 8090/19390 同时不可达，显示离线并保留原配置，解除拦截后点击重试恢复 8090。全程真实 8090 会话数保持 20，未发送消息。
- 学习（真实 18443 + 真实本机 Magpie）：`GET /api/learning-plans/status` 返回 `configured=true`、模型 `opendesign/deepseek-v4.1-flash-1214`；在 `/learning` 输入无敏感目标后实际生成 4 个完整步骤预览（约 9.6 秒），来源标识显示 `AI · opendesign/deepseek-v4.1-flash-1214`；刷新后仍已配置。未点击“确认保存”，计划列表保持 0，云端业务数据库 21 张表计数前后完全一致，浏览器未直连 3425，控制台无错误。
- 安全与边界：未授权/伪造 token 的受信请求返回 401，非受信 Origin 与无 Caddy 转发头的直连返回 403；未授权访问 18443 的 status 在携带合法来源头时返回 401。`/api/learning-plans`、`/api/learning-tracks` 等仍走云端（无本机标记）。上述为 V5 热修复当时记录，公网当时为 `138188d6... / 062e4715...`、`configured=false`；V6 发布后公网已更新为 `3f566810... / 6c50f6e8...`，云端学习状态仍为 `configured=false`，公网/云端均未部署学习网关，18443 仍由本机 19443 提供学习生成。
- 重启持久化：强制重启本机学习网关 LaunchAgent 后，`127.0.0.1:19443` 重新监听，18443 状态接口仍返回 200 且已配置；Caddy 由既有 watchdog 拉起的新进程仍使用新路由。

## 限制与注意事项

- V6 已重新发布云端（含云端管家），但公网入口仍不能调用 Mac 本机排查助手或 Mac 本机 Magpie 学习/管家网关；本机助手与模型能力仍应使用 `https://127.0.0.1:18443/`。浏览器非安全上下文限制未放宽，未为了云端发布开放 Mac 端口或云端代理。
- 网关依赖本机 Node 22、LaunchAgent、本机 Magpie `127.0.0.1:3425`、18443 Caddy 与 19080 隧道（用于校验登录）；任一不可用时返回明确中文错误或离线提示，不伪造结果。云端服务不可达时无法验证登录，学习接口返回 503。
- 本机 18443 静态前端现与云端 V6 公网入口同为 `3f566810...`；后续若重新发布云端或重新安装 Mac 包/运行 `setup-desktop-https.sh`，须同步本机 Caddy 路由与 LaunchAgent 配置，否则本机模型入口会被覆盖。
- 未修改真实 Magpie 配置、日志或密钥文件，未发送真实排查消息，未触发业务工具，未向正式业务库写入测试数据，未恢复 Electron 打包。V6 云端发布记录见 [`releases/2026-12-31-v6-cloud-steward.md`](releases/2026-12-31-v6-cloud-steward.md)。
