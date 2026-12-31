# V6 工作台管家腾讯云发布记录（2026-12-31）

## 发布结论

- 状态：已发布并完成只读验收。腾讯云正式主服务、旧客户端 sidecar、公共静态目录、公网 `/steward` 与云端受限管家网关均已切换到 V6。
- 切换时间：`2026-12-31 15:31 CST`。
- 代码边界：`/Users/luyan/workspace/luyan_workspace/personal-workbench`，分支 `main`，发布前 HEAD `0af7098`；代码、测试与生产静态提交为 `9ca4c46`，已推送 `origin/main`，本发布记录随后的文档提交同步。未恢复 Mac 桌面打包，未改动 Electron 客户端。
- 网络与鉴权边界：未改防火墙、公网端口、登录鉴权、主服务原有环境变量或数据库路径；仅新增云端回环管家服务与 Caddy 精确 `/api/steward/*` 同源反代，未开放目的地为 Mac 的通用代理或 frp。

## 制品

| 项目 | 值 |
| --- | --- |
| 后端 JAR | `backend/target/personal-workbench-backend-1.0.0.jar`，63,131,491 bytes |
| JAR SHA-256 | `6c50f6e8cdec848a30f82442c8e3188e925d0849189567e132ffa703199d03d7` |
| 前端入口 | `frontend/dist/index.html` |
| 前端入口 SHA-256 | `3f5668103b39d05169e13e1e9f8967bcc5bfde1af30b340505cc0c2b2ef1211f` |
| 前端清单 | 859 个文件（`frontend/dist` 与 `backend/src/main/resources/static` 一致） |

- 线上主服务 `/opt/personal-workbench/app/app.jar`、旧客户端 sidecar `/opt/personal-workbench/sidecar/app/app.jar` 与公网 `/opt/personal-workbench/web/index.html` 哈希均与上述制品一致；公网 `http://101.34.207.232/` 与 `/steward` 返回新入口，首屏 JS 资源返回 200。
- 生产构建不启用 Vite `/__tracebot` 或 `/api/steward` 开发代理；公网 `/__tracebot/api/...` 返回 SPA HTML（200 `text/html`），不是可用代理。制品扫描未发现 `admin123`、虚构示例问题、测试端口或 `Bearer sk-`。
- 本机 18443 静态入口哈希同为 `3f566810...`，与云端 V6 一致。

## 云端部署与模型

- 主服务：systemd `personal-workbench`（用户 `workbench`），`/opt/personal-workbench/app/app.jar`，`127.0.0.1:8080`；切换后运行正常。
- 旧客户端 sidecar：`/opt/personal-workbench/sidecar/app/app.jar`，`127.0.0.1:18080`，沿用 `/opt/personal-workbench/data/workbench.db`、`/opt/personal-workbench/uploads` 与 `reminder.enabled=false`；既有 `18081` 隔离 sidecar 未触碰。
- 工作台管家：systemd `personal-workbench-steward`（用户/组 `workbench`，已启用），工作目录 `/opt/personal-workbench/steward`，启动 `/usr/bin/node /opt/personal-workbench/steward/steward-gateway.mjs`，仅监听 `127.0.0.1:19444`。单元使用 `NoNewPrivileges=true`、`PrivateTmp=true`、`ProtectSystem=strict`、`ProtectHome=true`、`ReadWritePaths=/opt/personal-workbench/steward` 与 `UMask=0077`。
- 管家服务环境：`PWB_LOCAL_STEWARD_PORT=19444`、`PWB_LOCAL_STEWARD_TRUSTED_ORIGIN=http://101.34.207.232`、`PWB_LOCAL_STEWARD_API_BASE=http://127.0.0.1:8080`、`PWB_LOCAL_STEWARD_MODE=cloud-steward`、`PWB_LOCAL_STEWARD_ALLOW_UNCONFIGURED=1`、`PWB_LOCAL_STEWARD_LEDGER=/opt/personal-workbench/steward/ledger.json`、`PWB_LOCAL_STEWARD_CONFIG=/opt/personal-workbench/steward/model-config.json`。
- 反向代理：`/etc/caddy/acli.d/routes/personal-workbench.caddy` 在 `/api/*` 之前新增精确 `handle /api/steward/* { reverse_proxy 127.0.0.1:19444 }`；其余 `/api/*`、`/uploads/*` 与静态服务保持原拓扑。原 Caddy 配置 `admin off`，`systemctl reload caddy` 无法经 admin API 执行，改为 `systemctl restart caddy`；`Caddyfile` 与既有 `:80/:443` 暴露未改，未新增公网端口。
- 云端模型：从本机既有 Magpie/Open Design 配置中识别到对应 OpenAI 兼容上游与访问凭据，在云服务器 curl 确认上游可达、模型可用后，仅把端点、模型与认证写入 `/opt/personal-workbench/steward/model-config.json`（`0600 workbench:workbench`，不写入 Git、前端、日志、文档或报告）。云端使用裸模型名 `deepseek-v4.1-flash-1214`（带 `opendesign/` 前缀在该上游不接受）。该上游访问可能随既有 Open Design access 失效，后续只需更新此 0600 私有文件并重启已核实的 `personal-workbench-steward`。
- 未配置降级：当 `model-config.json` 缺失或无效且 `ALLOW_UNCONFIGURED=1` 时，健康接口返回 `configured=false/ready=false` 与中文提示，前端显示“当前公网入口未配置模型服务，请在本机打开 https://127.0.0.1:18443/steward 使用 AI 管家；手动管理功能不受影响”，输入框禁用且不反复报错或无限转圈。本次通过浏览器响应拦截验证该界面降级，未改动线上已配置状态。
- 云端学习模型仍为未配置：`GET /api/learning-plans/status` 返回 `configured=false`，本轮未部署云端学习网关，云端学习页保留手动创建能力；云端业务数据、计划保存和列表仍走腾讯云原服务。

## 上线前备份与回退

- 受保护备份目录：`/opt/personal-workbench/backups/v6-release-20261231-152120`（目录 `700 root:root`，文件 `600`）。
- 内容：`app-before.jar`、`sidecar-app-before.jar`、`web-before.tar.gz`、`uploads-before.tar.gz`、`workbench-before.db`、停机后最终一致性备份 `workbench-before-final.db`、`personal-workbench.service`、`Caddyfile`、`personal-workbench.caddy`、`sidecar-ctl.sh`、`baseline.json`、`final-baseline.json`、`manifest.sha256`。
- 校验：`sha256sum -c manifest.sha256` 通过；SQLite 备份 `integrity=ok`；备份目录权限复核为 `700`。
- 回滚主服务：核对进程归属后恢复 `app-before.jar` 到 `/opt/personal-workbench/app/app.jar`，执行 `systemctl restart personal-workbench`。
- 回滚 sidecar：恢复 `sidecar-app-before.jar` 到 `/opt/personal-workbench/sidecar/app/app.jar`，使用 `/opt/personal-workbench/sidecar/sidecar-ctl.sh stop/start`（环境 `WORKBENCH_REMOTE_SIDECAR_DIR=/opt/personal-workbench/sidecar`）。
- 回滚静态：先备份当前 `/opt/personal-workbench/web`，再从 `web-before.tar.gz` 恢复；旧 hashed assets 在本次切换中已保留，便于已打开旧页面完成懒加载。
- 回滚管家：停止并禁用 `personal-workbench-steward`，在 Caddy 路由中移除 `/api/steward/*` 反代段并 `systemctl restart caddy`；`/steward` 页面仍可保留但会提示网关离线/未连接，不影响原业务 API。可保留 `/opt/personal-workbench/steward/model-config.json`（0600）待后续恢复，不进入版本库。
- 数据库禁止机械覆盖：若回滚前已有新业务写入，先停止相关服务并另备份当前数据库，再决定是否只回滚 JAR 并保留兼容表结构。V6 仅幂等执行 `SchemaMigrator`，未新增正式数据表；只有确认无新增业务数据时，才可用 `workbench-before-final.db` 全量恢复。

## 数据与迁移

- 正式库 `/opt/personal-workbench/data/workbench.db`：发布前、切换后及本轮只读模型查询后均为 `integrity_check=ok`、`journal_mode=delete`、21 张表。
- 21 张表行数前后完全一致：`ai_api_token=0, attachment=1, capability=17, daily_plan=163, field=49, inbox_task=4, issue_record=0, issue_timeline=0, issue_tracebot_record=0, learning_plan=0, learning_plan_step=0, learning_track=0, project=7, requirement=8, resource_link=4, task=149, task_content=49, task_field_value=217, tracebot_config=0, user=1, view=12`。
- 20 张带时间列的表最新时间均与备份 `final-baseline.json` 一致；`inbox_task` 具备 `scheduled_date/category/completed_at` 增量列，历史行保留；用户数保持 1，未创建默认管理员。
- 本轮未向正式库写入测试业务数据；公网真实模型只读查询前后无新增/修改记录。
- 云上隔离验证使用独立临时库与端口 `18186/18187/19446`、虚构样本：正式库副本迁移后 21 张表计数一致；真实模型生成独立待办草稿约 `3030ms`，人工确认写入约 `81ms`，重复确认返回 `duplicate=true` 且不重复写入；验证实例已停止，未用于正式切换。

## 只读线上核验

- 静态与制品：主服务、sidecar、公网 `/opt/personal-workbench/web/index.html` 哈希均为 `6c50f6e8...` / `3f566810...`；`http://101.34.207.232/` 与 `/steward` 200，首屏 JS 200。
- 鉴权：未授权 `/api/projects`、`/api/learning-plans/status` 均 401；`/api/steward/health` 匿名 401、无效 Bearer 401、非受信 `Origin: http://evil.example` 403；带有效会话与受信 `Origin: http://101.34.207.232` 返回 200 `code=0, configured=true, ready=true, model=deepseek-v4.1-flash-1214, mode=cloud-steward`。
- 真实聚合（只读）：活跃项目 `4`，需求列表 `7`，问题 `0`；今日跟进/待办查询返回 `0` 条空结果，来源显示项目任务 `124`、独立任务/未安排 `0`。管家不伪造空结果或统计。
- 公网真实浏览器（独立隔离 profile，`http://101.34.207.232`）：38 项断言通过，覆盖登录、五项导航、顶栏抽屉与独立 `/steward`、真实模型只读查询、来源计数、原记录点击跳转及切范围会话保留、深色主题、390px 无横向溢出、公网 `/assistant` 友好引导至 `https://127.0.0.1:18443/assistant` 且不请求 `8090`、问题卡片“交给排查”不跳离/不弹窗并提示 18443、未配置模型降级横幅与输入禁用；控制台 error、未捕获异常、HTTP 4xx/5xx 均为 0。
- 真实模型只读查询耗时与结果（公网交互实测）：抽屉“我目前有哪些项目？”约 `2.1–2.4s`，返回 4 条项目卡片与来源“项目 4”；独立页“今天有哪些待办？”约 `1.7–1.8s`，返回 0 条卡片并说明空结果与数据来源；“我目前有哪些项目？分别有哪些未完成的需求？”约 `2.4–4.8s`，返回 7 条真实需求卡片与来源“需求记录 7”。混合问法本轮偏向需求列表、未同时展开项目列表，属于模型规划的已知局限，卡片与来源均为真实云端查询结果，不是示例数据。
- 截图（真实业务文字已替换为“业务记录已脱敏”，不含账号/令牌/明细）：
  - `/Users/luyan/.orca/bots/bot-8/personal-workbench-v6-cloud-steward.png`
  - `/Users/luyan/.orca/bots/bot-8/personal-workbench-v6-cloud-steward-mobile.png`
  - `/Users/luyan/.orca/bots/bot-8/personal-workbench-v6-cloud-assistant.png`
  - `/Users/luyan/.orca/bots/bot-8/personal-workbench-v6-steward-formal.png`（18443 本机空会话只读）
- “交给排查”在公网由前端安全边界阻止直连 8090；通过浏览器请求拦截构造脱敏 handoff 响应验证提示与不跳转。未打开 8090、未发真实排查消息、未开放 frp 或云端代理。
- 未配置模型横幅通过浏览器请求拦截 `health` 返回未配置验证，未改动线上模型配置或服务。

## 本机 18443 回归（未被云端发布影响）

- 既有入口 `https://127.0.0.1:18443/` 的本地 Caddy 静态与业务 API 隧道、本机学习网关（19443，固定本机 Magpie）、本机管家 LaunchAgent（19444，固定本机 Magpie）及既有 `19080 → 18080` 隧道继续工作；未触碰真实 8090 服务和 Magpie 配置。
- 只读浏览器回归 22 项通过：18443 登录、顶栏“工作台助手”抽屉、`/steward` 桌面与 390px 无溢出、`/knowledge` 打开抽屉保持整个工作台范围、干净会话无关注条/真实业务消息、学习状态 `configured=true` 且模型 `opendesign/deepseek-v4.1-flash-1214`、`/assistant` 显示本机已连接并可加载真实 `8090` 历史会话 `20` 条；读取前后会话数 `20 → 20`，未发送消息；控制台/HTTP 错误为 0。
- 本机管家 `/api/steward/health` 经 18443 返回 `ready=true`，模型 `opendesign/deepseek-v4.1-flash-1214`，与云端模型配置互相独立。

## 验证命令与结果

- 前端：`cd frontend && npm test` 21 项通过；`npm run build` 通过。
- 后端：`JAVA_HOME=/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home mvn -s maven-settings.xml -Dtest=LearningPlanServiceTest,LearningPlanAiGatewayTest,LegacySchemaMigrationTest,StandaloneTaskServiceTest,V2ServiceTest,WorkbenchExtensionServiceTest,IssueAiServiceTest,RequirementAiServiceTest,ApiTokenScopeIntegrationTest test` 28 项通过；`mvn -s maven-settings.xml -DskipTests package` 通过。
- 本机网关：`node --test scripts/local/learning-gateway.test.mjs scripts/local/steward-gateway.test.mjs scripts/local/steward-reference.test.mjs` 39 项通过（学习 11、管家 20、本地指代追踪 8）。
- `git diff --check` 通过；`manifest.sha256` 备份复核通过。
- 未执行 Electron 桌面端打包或真实客户端发送排查消息；未在正式库执行写接口或调用公司工具。

## 限制

- 云端管家模型为单一路由，混合问法可能只返回其中一类（例如“项目 + 未完成需求”本轮只展开需求）；需要完整两类时可拆成两问。模型输出与规划存在随机性，失败时页面会显示中文错误而非伪造结果。
- 云端模型凭据来自既有 Open Design access，可能随 access 过期；仅存云端 `0600 model-config.json`，更新后只重启已核实的 `personal-workbench-steward`，不影响登录鉴权、数据库或 Mac 18443。
- 公网 HTTP 页面受浏览器安全上下文限制，不能直接访问主人 Mac 的 `127.0.0.1:8090` 排查助手；正确入口为既有受信 HTTPS `https://127.0.0.1:18443/assistant`。未通过公网代理、frp 或放宽 CORS/安全策略绕过。
- 云端学习模型仍未配置；本机 18443 学习生成继续走本机 19443 + Magpie。云端学习计划的手动创建与持久化不受影响。
- 正式库未做写入验收；写入/确认/防重/部分失败重试已在云端隔离库 + 真实模型 + 虚构数据验证。未做真实 Electron 桌面壳验收或 Mac 打包。
- 本轮未输出也不在文档中保存任何模型密钥、Bearer、登录口令、Cookie、JWT、客户数据或真实业务明细；截图相关业务卡片与回复已做 DOM 脱敏。
