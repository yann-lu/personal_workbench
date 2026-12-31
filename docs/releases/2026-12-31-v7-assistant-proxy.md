# V7 排查助手同源代理修复与发布记录（2026-12-31）

## 发布结论

- 状态：本机 18443 与公网静态已完成修复并验收。云端主服务 JAR、旧客户端 sidecar、systemd 配置、Caddy、鉴权与数据库均未修改、未重启；本机 18443 隧道与学习/管家 LaunchAgent、真实 8090 TraceBot 均保持运行。
- 根因：生产前端在回环页面仍让浏览器直连 `http://127.0.0.1:8090`，而 18443 Caddy 没有 `/__tracebot` 同源代理；浏览器代理/VPN、HTTPS 策略、旧缓存或 localStorage 残留会使请求失败，代理失效返回 SPA HTML 时也可能被误当成可用响应。
- 代码边界：`/Users/luyan/workspace/luyan_workspace/personal-workbench`，分支 `main`，发布前 HEAD `5efbaf4`；代码、测试、模板与后端静态提交为 `7601d13`，已推送 `origin/main`，本发布记录随后同步。未提交任何密钥、本地私有配置、临时库或安装包忽略目录。

## 制品与发布范围

| 项目 | 值 |
| --- | --- |
| 前端入口 | `frontend/dist/index.html` |
| 前端入口 SHA-256 | `ccabfd01740daa189af7f5ab69915ef7e1a965c61890e9154e1276150b06186a` |
| 前端清单 | 859 个文件；`frontend/dist`、`backend/src/main/resources/static`、云端 `/opt/personal-workbench/web` 一致 |
| 云端 JAR | 未变化，仍为 V6 的 `6c50f6e8cdec848a30f82442c8e3188e925d0849189567e132ffa703199d03d7` |

- 云端仅替换公网静态入口并保留旧 hashed assets；`http://101.34.207.232/` 与 `/assistant` 返回新入口，首屏 JS/静态资源 200。
- 本机 18443 静态 root 指向仓库 `frontend/dist`，与公网新入口哈希一致。
- 生产构建不启用 Vite 本地代理；18443 的 `/__tracebot` 由本机回环 Caddy 提供，公网服务器无该代理，未开放 Mac 8090 或通用代理。

## 修复内容

- `frontend/src/features/assistant/local-entry.ts`：回环页面（`127.0.0.1` / `localhost` / `[::1]`）默认请求同源 `/__tracebot`，非本机来源不自动把回环地址当请求基址；显式非默认合法回环根仍兼容，旧默认直连地址与 19390 等旧预览端口配置自动清理并回退同源通道。
- `frontend/src/features/assistant/assistant-response.ts`：严格校验 JSON `content-type`、可解析 envelope 与 SSE `text/event-stream`，代理返回 SPA HTML、空配置或错误结构时明确判错。
- `frontend/src/features/assistant/tracebot-client.ts`：统一经 `resolveAssistantRequestBase` 构造请求，JSON 请求与非空有效配置校验；SSE 路径同样走同源代理。
- `frontend/src/features/workbench/TraceBotPage.vue`：连接与回退文案区分同源通道；公网 `/assistant` 显示“请在本机打开排查助手”以及“打开本机入口”“复制地址”主操作，不显示“无法连接本机排查助手”红色错误，也不请求 8090。
- `scripts/package/templates/bin/setup-desktop-https.sh`：生成的 Caddyfile 永久包含 `/__tracebot/* -> 127.0.0.1:8090`（`flush_interval -1`）、学习 `status/generate` 精确路由到 19443、`/api/steward/*` 到 19444、其余 API 到 19080 与本机静态 SPA 回退；支持 `WORKBENCH_STATIC_ROOT` 指定静态目录，默认优先仓库 `frontend/dist`，否则安装包 `web`。
- `scripts/package/templates/config/desktop.env.example`、`scripts/package/templates/README.md`：补充静态 root 与本地能力路由说明。
- `frontend/tests/assistant-local-entry.test.mjs`：新增同源默认、旧 19390 清理、失效自定义回退、HTML/非 JSON/非 SSE 判错与公网边界测试；前端测试共 23 项。

## 本机 18443 生效过程

- 生效配置：`dist/personal-workbench-1.0.0-macos-20261221/config/desktop-https/Caddyfile` 与安装包内 `setup-desktop-https.sh` 已同步；旧配置与脚本备份在 `/tmp/pwb-v7-assistant-proxy-20261231-170321`。
- 证书已存在，仅运行生成逻辑并 `caddy validate` 通过；未动 SSH 隧道 `19080`、学习网关 `19443`、管家网关 `19444`。
- Caddy 配置为 `admin off`，不能通过 admin API 优雅 reload；核对旧 Caddy PID 归属后只重启了该 Caddy，新 PID `84561` 监听 `18443`。真实 8090 TraceBot PID `97002` 未重启。
- 18443 `/__tracebot/api/harness/config/effective` 返回 JSON 200；Caddy 模板后续重新生成不会再丢失本地路由。

## 上线前备份与回退

- 本机备份：`/tmp/pwb-v7-assistant-proxy-20261231-170321`（现有 Caddyfile、安装目录脚本与相关文本备份）。回退时恢复该 Caddyfile/脚本，核对归属后重启本机 Caddy；不影响云端或本机隧道。
- 云端备份：`/opt/personal-workbench/backups/v7-static-20261231-170948`（目录 `700 root:root`，文件 `600`），包含 `app-before.jar`、`sidecar-app-before.jar`、`web-before.tar.gz`、SQLite 一致性备份、`baseline.json`、`manifest.sha256`；`sha256sum -c manifest.sha256` 通过，SQLite `integrity=ok`。
- 云端回滚：先备份当前 `/opt/personal-workbench/web`，再从 `web-before.tar.gz` 恢复静态目录。JAR、sidecar 与数据库本轮未改，无需恢复；禁止用旧库机械覆盖可能的新业务写入。
- 临时云端验证副本已清理，仅保留受保护备份。

## 验证

- 前端：`npm test` 23 项全部通过；`npm run build`（Vue TS 类型检查 + Vite 生产构建）通过；`frontend/dist` 与 `backend/src/main/resources/static` 入口哈希一致。
- 脚本与配置：`bash -n` 检查仓库模板和生效安装脚本通过；生效 Caddyfile `caddy validate` 通过；`git diff --check` 通过。
- 拦截 8090 真实浏览器验收（`https://127.0.0.1:18443/assistant`）：通过 CDP 拦截并 abort 浏览器对 `http://127.0.0.1:8090/**` 和 `http://localhost:8090/**` 的所有请求；页面仍显示“本机已连接”、Skill 2、MCP 2，历史会话只读加载成功，代理请求数正常、无被拦截直连请求。
- 脏配置恢复：注入 V3 旧键 `http://127.0.0.1:19390/tracebot/` 与当前键 19390 后自动清理并连接；注入不可达 `19399` 自定义回环地址后自动回退同源通道并持久化默认概念地址；刷新及切到 `/work` 再返回仍在线；同页无新窗口，无 console error/exception/HTTP 错误。
- SSE：使用独立临时 Caddy 站点（18444）和本地 mock（19491），同一 `handle_path /__tracebot/*` 与 `flush_interval -1`；3 个 chunk 分别约 `13ms / 358ms / 722ms` 到达，上游收到已剥离前缀的 `/api/agent/stream`。未向真实 8090 发送消息。
- 公网 `/assistant`：真实浏览器确认显示“请在本机打开排查助手”“请用本机入口”与主按钮“打开本机入口”（`https://127.0.0.1:18443/assistant`）及“复制地址”；不出现“无法连接本机排查助手”红错，不请求 8090；点击主按钮在同一标签页跳转 18443。
- 18443 回归：首页、`/steward` 在线、`/learning` 已配置且模型 `opendesign/deepseek-v4.1-flash-1214`、`/assistant` 在线；1440/390 宽度无横向溢出，控制台/HTTP 错误与未捕获异常为 0。
- 只读数据边界：真实 8090 历史会话本轮首次只读查询为 21 条，验收前后仍为 21 条，本轮未发送任何消息或触发模型；交接所提 20 条与现场不符，以本轮 API 实际结果为准。
- 云端正式库只读对比：`integrity=ok`，21 张表行数前后一致：`ai_api_token=0, attachment=1, capability=17, daily_plan=163, field=49, inbox_task=4, issue_record=0, issue_timeline=0, issue_tracebot_record=0, learning_plan=0, learning_plan_step=0, learning_track=0, project=7, requirement=8, resource_link=4, task=149, task_content=49, task_field_value=217, tracebot_config=0, user=1, view=12`；带时间列的最新时间未变；未写业务测试数据。
- 界面证据（不含账号、令牌、日志或业务明细）：
  - `/Users/luyan/.orca/bots/bot-8/personal-workbench-v7-assistant-proxy.png`
  - `/Users/luyan/.orca/bots/bot-8/personal-workbench-v7-assistant-proxy-recovered.png`
  - `/Users/luyan/.orca/bots/bot-8/personal-workbench-v7-public-assistant.png`

## 限制与注意事项

- 已打开旧页面的浏览器可能仍缓存旧 JS，需 `Cmd+Shift+R` 强制刷新；更新后回环页面不再直连 8090。
- 公网 HTTP 仍受浏览器私有网络/安全上下文限制，不能访问 Mac 回环 8090；正确入口是 `https://127.0.0.1:18443/assistant`。未通过云端代理、frp、降低 CORS 限制或新增公网端口绕过。
- SSE 用独立 mock + 临时 Caddy 验证流式未缓冲；为避免产生真实排查会话，未向真实 8090 发送流式消息。真实 8090 的只读配置、Skill、MCP 和历史会话经同源代理已验证。
- Caddy 因 `admin off` 使用已核实归属的单进程重启生效；隧道 19080、本机学习 19443、本机管家 19444 与真实 TraceBot 8090 未重启或改动。未恢复 Mac 桌面打包，未部署云端 JAR 或改动云端数据库/鉴权。
