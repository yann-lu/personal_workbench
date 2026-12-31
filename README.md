# 个人工作台（Personal Workbench）

单人使用的个人工作台，用「多维表格」管理项目任务，并为每个任务提供可写 Markdown、可贴图片的独立详情页。服务可部署在本机或云端，Mac 授权目录的资料只保存在本机。

现有设计见 [`docs/01-设计文档.md`](docs/01-设计文档.md)；项目现状、约定与新版 UI 规范见 [`PROJECT.md`](PROJECT.md)。
需求、排障、本地 Markdown 索引与云端/本地数据边界见 [`docs/02-工作台能力扩展方案.md`](docs/02-工作台能力扩展方案.md)（一期阶段 0–4 已增量实现；验收状态见文档）。

## 功能

- 项目管理：新建 / 重命名 / 归档 / 删除，侧栏切换
- 任务字段：7 个内置字段（任务名、状态、优先级、负责人、开始/截止时间、备注）+ 自定义字段（文本、数字、单选、多选、日期、成员）
- 表格视图：自研虚拟滚动、行内编辑自动保存、分组（可折叠）、多条件排序/筛选、字段显隐、列宽拖拽、行拖拽排序、TSV 复制
- 看板视图：按单选字段分列，卡片拖拽改状态
- 多视图：每视图独立保存分组/筛选/排序/字段配置
- 任务详情：独立 URL，Markdown 编辑器（斜杠菜单、源码/预览切换、图片粘贴/拖拽上传、代码高亮），800ms 防抖自动保存，沉浸写作模式
- 今天首页（精简）：只保留日期标题、快速添加任务、今天要做的事与排查助手入口；逾期与今天合并，已完成默认收起
- 能力库：统一记录 MCP / Skill / Function Calling，支持类型/标签/状态/收藏、批量删除、Markdown 笔记、本地目录导入与配置复制；Mac 桌面版可扫描本地目录、从 Magpie 同步并一键安装
- 需求与问题：需求复用现有 `task` 与项目状态；`/requirements` 默认服务端分页列表（`GET /api/requirements?page=&size=`，每页 20），点击进详情，「新增需求」/详情「编辑」显式进入表单；`/issues` 同款分页交互；`?new=1` 深链可直达新增；不带分页参数时接口仍返回数组（首页兼容）
- AI 写入：MCP/CLI + `packages/workbench-client` 调用 `/api/ai/issues` 与 `/api/ai/requirements`（`record_*` 幂等键或规范化需求链接）；`wb_` 令牌可选 `scopes`（`issues`/`requirements`，省略=全量）；见 [`docs/03-ai-assistant-mcp-cli.md`](docs/03-ai-assistant-mcp-cli.md)
- 知识检索与搜索：知识库只保留检索、浏览和打开笔记；旧 `/resources` 重定向到 `/knowledge?view=resources` 只读兼容，已有资源记录保留并可打开/复制，不再提供管理、编辑或上传本地 Markdown 入口；统一搜索分源显示项目、任务、问题、资源与授权 Markdown
- 本地资料：Mac 桌面端授权工作/学习目录，目录树浏览与授权目录内编辑/新建 `.md`（保存写回原文件），增量索引与排除规则；普通浏览器显示本地不可用状态
- 深色/浅色主题、侧栏菜单自定义（排序/隐藏，仅本设备）、⌘K 命令面板、快捷键、骨架屏、空状态、404、响应式
- V2 五入口保留：`/` 今天、`/work` 工作、`/knowledge` 知识库、`/learning` 学习、`/toolbox` AI 工具箱；桌面侧栏和窄屏底栏均可切换
- 今日任务（精简）：输入标题提交即创建今天独立任务，默认不选项目，分类与项目收在“更多选项”；支持勾选完成/撤销、编辑、改期、设为未安排、关联已有项目；复用原 `inbox_task`，不建虚拟项目
- 未安排与旧链接兼容：独立收件箱菜单/首页按钮已移除；旧无日期记录保留，在 `/today` 的“未安排”筛选找回并可“安排今天”；旧 `/inbox` 自动跳转 `/today?filter=unscheduled`
- 工作分区导航：项目、需求、问题、今日任务、排查助手在列表、详情、搜索直达、刷新和窄屏下持续可见可点，原表格/看板/视图与筛选保留
- 站内排查助手（`/assistant` 内嵌）：工作台原生子页复用本机 TraceBot 接口，不新开窗口、无弹窗；本机 18443 默认经同源 `/__tracebot` 代理访问 127.0.0.1:8090，不依赖浏览器直连；主导航直达 `/assistant` 不强制关联问题，问题深链 `?issue=:id` 与旧 `/issues/:id/trace` 兼容保留，脱敏摘要经人工确认后才填入输入框且不自动发送，人工确认后才回填状态/根因/下一步与时间线
- 工作台助手（V6 已发布腾讯云，并保留本机 18443）：`/steward` 独立页与顶栏全局右侧抽屉共享会话和范围；公网云端与 18443 本机均提供相同页面，云端经同源 `/api/steward/*` 受限网关接入已配置模型；自动识别当前项目/整个工作台，白名单查询当前权限下的项目、需求、问题时间线与待办；自然语言新增先生成可编辑草稿，用户显式确认才写入并防重/可重试；问题卡片可站内交接已有 `/assistant`，不自动发送排查消息
- 一句话学习计划：打开 `/learning` 输入一句目标，可填当前基础与每日分钟；AI 生成为有序步骤并带“做什么/如何验收”，支持预览、修改、增删/排序、重新生成、确认保存，确认前不落库、不创建项目/任务；进入后按真实完成/撤销显示当前一步、下一步和进度
- 继续学习与旧进度：旧学习关联仍只引用已有任务和不透明本地笔记标识，进度从任务子任务实时派生并保留在折叠区；示例数据只用于虚构演示，不写入正式数据
- AI 工具箱：按 Skill / MCP / 项目 / 评测四组查找公开摘要并跳转既有能力库、项目或资源入口，不另造专业系统或评测平台

## 精简版怎么用

1. 打开 `/` 首页或“工作 → 今日任务” `/today`；两者首屏都是“快速添加今天任务 + 今天要做”。输入标题提交即创建当天独立任务，默认不归属任何项目；需要时可展开“更多选项”选分类或已有项目。
2. 直接勾选完成或点“撤销”；行内菜单可编辑标题、改到明天/指定日期、设为未安排或关联已有项目。逾期与今天合并为紧凑列表，已完成默认收起；关联项目后会生成真实项目任务并保留日期，原独立记录不再重复显示。
3. 需要找回旧任务时，在 `/today` 切换“未安排”筛选；旧 `/inbox` 链接自动重定向到 `/today?filter=unscheduled`，旧无日期记录仍在列表中，点击“安排今天”即可回到今日。`/api/inbox` 与 `inbox_task` 历史数据保留，不强制补日期。
4. 知识库 `/knowledge` 只做检索、浏览和打开笔记；不再显示“管理资源”、资源编辑或上传入口。旧 `/resources` 链接自动转到 `/knowledge?view=resources`，只读展示已有资源并可打开/复制。
5. 学习 `/learning` 打开即可输入一句目标（如“我是 Java 后端，想每天用 20 分钟学习 Agent 评测”），可选基础与每日分钟；生成预览可修改、增删/排序步骤、重新生成，确认后才保存。手动创建始终可用；保存后按实际完成/撤销推进当前一步与下一步，旧版任务关联进度保留在折叠区。
6. 站内排查助手从首页按钮、工作页按钮或工作分区“排查助手”进入 `/assistant`；页面内嵌加载本机 TraceBot，不弹窗，不自动关联问题。需要关联时使用 `/assistant?issue=:id` 或旧 `/issues/:id/trace`。在 `https://127.0.0.1:18443` 等本机回环页面，默认经同源 `/__tracebot` 代理访问 `127.0.0.1:8090`，不依赖浏览器直连；显式保存非默认合法回环根仍兼容；旧 19390 等失效预览配置会自动清理并回退同源通道，自定义回环入口网络失败/超时也会恢复默认。HTTP 401/403、代理返回非 JSON/HTML 等会明确报错，不会误标在线。公网 HTTP `/assistant` 不请求本机 8090，直接给出“打开本机入口 / 复制地址”操作。

### 工作台管家怎么用（云端 V6 与本机 18443）

- 公网入口：`http://101.34.207.232/steward`，或在任意页面点顶栏“工作台助手”打开右侧抽屉；云端管家经同源 `/api/steward/*` 由 systemd `personal-workbench-steward`（仅监听 `127.0.0.1:19444`）提供，模型走云端 0600 私有配置中的可达上游与 `deepseek-v4.1-flash-1214`，业务数据与鉴权仍走腾讯云原服务。公网 HTTP 页面受浏览器安全上下文限制不能直连 Mac 回环 `8090`，问题卡片点“交给排查”会提示改用 `https://127.0.0.1:18443/assistant`，不跳转、不弹窗、不开放代理。
- 本机入口：`https://127.0.0.1:18443/steward`（或顶栏抽屉）。本机 Caddy 将 `/api/steward/*` 精确转到本机 LaunchAgent `19444`（固定真实 Magpie），其余业务 API 仍走 `19080` 腾讯云 sidecar；以下步骤同时适用于公网与本机（排查助手直连步骤需在本机 18443 使用）。
1. 打开 `https://127.0.0.1:18443/steward`（公网为 `http://101.34.207.232/steward`），或在任意页面点顶栏“工作台助手”打开右侧抽屉；抽屉保留当前页面，`Esc` 关闭，独立页与抽屉共享会话。
2. 进入项目、问题或需求页面时范围自动跟随该项目；也可在管家顶部显式切换“整个工作台（含无项目任务）”或某个项目。存在未确认草稿时不能切换范围，避免草稿写错项目。
3. 直接自然语言提问，例如“未解决的问题有哪些”“整个工作台里第二个项目有哪些没解决的问题”“星河的需求和问题一起看”“刚才第二项进展到哪了”；也可以直接说“记个问题/待办”。整个工作台范围内可用项目序号或名称限定项目，查询结果会展示实际范围、统计、来源与可点击原记录链接，空结果和网关/模型故障分开展示。
4. 点开查询结果里的原记录后，抽屉仍可继续问“它现在什么状态”；焦点只传记录类型与 ID，服务端按权限解析最小标题和状态。管家在本地按轮次记最近实体与按类型区分的最近列表（问题/需求/待办/项目），隔多轮后说“刚才第二个问题”“排第二的那个需求”也不会套错类型；多候选会列出候选请你选。顶部“正在关注”上下文条可一键清除关注，也可随时切换范围。
5. 刷新页面或跳到 `/today`、`/knowledge` 等无关页面后再打开抽屉或回到 `/steward`，会自动恢复原范围、正在关注的记录、会话消息与最近列表，可直接接着问“它/刚才第二个问题”，无需重新点名。会话与上下文只存在当前标签页 `sessionStorage`，关闭标签页不保留，也不包含任何登录令牌。
6. 新增内容先成为可编辑草稿，可改标题、关联项目/需求/问题/任务、日期和分类，或取消；关联“刚才那个问题”等指代也走同一套本地解析，草稿卡片会显示“确认后将关联到 问题「…」/所属项目”，确认前可点“查看原记录”核对。只有点击“确认”或在草稿待确认时输入明确“确认/就这样”才写入业务 API，带修改或条件的话不会直接写入。确认成功后会刷新相关列表并给出新记录链接；部分失败可重试且不会重复写入，失败提示留在页面内不遮挡输入框。
7. 问题卡片点“交给排查”只在当前工作台进入 `/assistant?issue=:id`，仍需你在排查页确认脱敏摘要并主动发送；排查回填仍由你人工确认。公网 HTTP 因浏览器安全限制不直连 Mac 回环，应使用上述 18443 地址。

### 学习模型配置

学习计划 AI 使用后端显式配置的 OpenAI-compatible 网关；默认未配置，未配置或不可达时页面明确提示并保留手动创建。仅在本机需要调用本机模型时显式设置地址（例如 `http://127.0.0.1:3425/v1`）：

```bash
export WORKBENCH_LEARNING_AI_BASE_URL=http://127.0.0.1:3425/v1
export WORKBENCH_LEARNING_AI_MODEL=opendesign/deepseek-v4.1-flash-1214
# 可选；仅由后端读取，不写入前端、不返回响应、不写日志
export WORKBENCH_LEARNING_AI_API_KEY=
export WORKBENCH_LEARNING_AI_TIMEOUT_SECONDS=60
```

生成只发送用户主动填写的一句话目标、当前基础与每日分钟，不查工作台数据库、不读本地私有资料，不依赖站内排查助手或云端访问本机。未配置、不可连接、超时或响应不可解析时显示明确中文提示并保留输入，可直接手动建计划；模型返回只作为预览，绝不当成固定模板或已保存进度。

Mac 正式受信入口 `https://127.0.0.1:18443/` 现通过本机回环受限网关使用已配置的本地 Magpie（模型 `opendesign/deepseek-v4.1-flash-1214`），只处理 `/api/learning-plans/status` 与 `/api/learning-plans/generate`；学习计划列表、保存、完成/撤销与删除仍由腾讯云服务持久化。该网关由本机 Node 22 LaunchAgent、0600 私有 Bearer 配置与既有 18443 Caddy/19080 隧道提供，不开放公网或通用代理，也不向模型转发登录 Cookie。公网 HTTP 与云端服务仍默认未配置；部署、验证和回滚见 [`docs/local-learning-gateway.md`](docs/local-learning-gateway.md)。

工作台管家在本机 18443 复用同一份 Magpie 私有配置与受限网关思路，经 Caddy 精确路由 `/api/steward/*` 到本机 `127.0.0.1:19444` 的独立 LaunchAgent。V6 起云端也部署同一网关代码与 `/steward` 页面：systemd `personal-workbench-steward` 以 `workbench` 用户仅监听 `127.0.0.1:19444`，Caddy 仅新增精确 `/api/steward/*` 反代，模型凭据仅存云端 0600 `model-config.json`，不进入 Git、前端或日志，未新增公网端口或放宽鉴权。它只负责查询规划与待确认草稿/确认写入；云端未把 Mac `3425/8090` 暴露到云机。运行、安全边界、备份、验证与回滚见 [`docs/local-steward.md`](docs/local-steward.md) 与 [`docs/releases/2026-12-31-v6-cloud-steward.md`](docs/releases/2026-12-31-v6-cloud-steward.md)。

## 环境要求

- JDK 17
- Maven 3.8+
- Node.js 18+（推荐 22）与 npm

## 1. 数据库

使用 SQLite，无需安装和初始化数据库：应用首次启动时会自动创建 `backend/data/workbench.db` 并建表（建表脚本为 `backend/src/main/resources/schema.sql`，幂等）。默认账号 `admin/admin123` 由应用启动时自动创建。

数据库文件路径可在 `backend/src/main/resources/application.yml` 中修改（`spring.datasource.url`）。

## 2. 启动

### 方式一：前后端分离开发（推荐开发时使用）

```bash
# 终端 1：后端（:8080）
cd backend
export JAVA_HOME=/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home
mvn -s maven-settings.xml spring-boot:run

# 终端 2：前端（:5173，自动代理 /api 与 /uploads 到 8080）
cd frontend
npm install
npm run dev
```

访问 http://localhost:5173 或 http://127.0.0.1:5173（开发服务请用 `--host 127.0.0.1` 时后端须放行 `127.0.0.1` 来源，默认 CORS 模式已含 `http://127.0.0.1:*`）

使用独立端口联调时，在 frontend 目录运行以下命令。后端需包含需求、问题、资源、搜索和能力库接口。仅检出前端快照并配合旧后端会出现 404。代理同时覆盖 /api 和 /uploads。

```bash
WORKBENCH_DEV_API_TARGET=http://127.0.0.1:18683 npm run dev -- --host 127.0.0.1 --port 15374 --strictPort
npm run build  # 在另一终端执行类型检查和生产构建
```

> 说明：本机全局 Maven 配置中的镜像已失效，仓库内置 `backend/maven-settings.xml`（阿里云镜像），执行 mvn 时需加 `-s maven-settings.xml`。

### 方式二：一体化部署（Spring Boot 托管前端产物）

```bash
bash scripts/build-frontend.sh          # 前端构建并复制到后端 static
cd backend
export JAVA_HOME=/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home
mvn -s maven-settings.xml -DskipTests package
java -jar target/personal-workbench-backend-1.0.0.jar
```

访问 http://localhost:8080 ，刷新任意前端路由不会 404。

### 方式三：Mac 桌面版（可选）

```bash
cd desktop
npm install
npm start        # 直接运行
npm run dist     # 生成 .dmg
```

桌面版仅在本机配置固定的 HTTPS 来源后加载云端工作台；入口不可用时显示自动重试提示页，恢复后自动进入。Markdown 目录默认零授权；能力库旧扫描和安装也需单独显式启用。配置与安全边界见 [`desktop/README.md`](desktop/README.md)。

### 方式四：隔离临时库预览（不改真实数据）

```bash
DIR=$(mktemp -d /tmp/pwb-v3-preview-XXXXXX)
export JAVA_HOME=/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home
(cd backend && WORKBENCH_LEARNING_AI_BASE_URL=http://127.0.0.1:3425/v1 \
  WORKBENCH_LEARNING_AI_MODEL=opendesign/deepseek-v4.1-flash-1214 \
  "$JAVA_HOME/bin/java" -jar target/personal-workbench-backend-1.0.0.jar \
  --server.address=127.0.0.1 --server.port=19582 \
  --spring.datasource.url="jdbc:sqlite:$DIR/workbench.db" \
  --workbench.upload-dir="$DIR/uploads" --workbench.reminder.enabled=false >"$DIR/backend.log" 2>&1 & echo $! >"$DIR/backend.pid")
(cd frontend && WORKBENCH_DEV_API_TARGET=http://127.0.0.1:19582 \
  TRACEBOT_DEV_TARGET=http://127.0.0.1:8090 \
  PATH=/Users/luyan/.nvm/versions/node/v22.22.1/bin:$PATH \
  ./node_modules/.bin/vite --host 127.0.0.1 --port 19573 --strictPort >"$DIR/frontend.log" 2>&1 & echo $! >"$DIR/frontend.pid")
# 打开 http://127.0.0.1:19573 ，默认账号 admin / admin123
# 停止前核对 PID 命令属于 $DIR / 19573 / 19582，再执行：
# kill $(cat "$DIR/frontend.pid") $(cat "$DIR/backend.pid")
```

隔离预览只使用临时 SQLite、临时上传目录与本机回环端口；不使用真实工作区数据库，不连接生产或云端。需要虚构示例数据时，只在临时库内通过 API 创建；正式代码和默认空库不硬编码业务数据。Vite 开发/隔离预览提供 `/__tracebot` 同源代理到 `TRACEBOT_DEV_TARGET`（默认 `http://127.0.0.1:8090`）；本机受信 18443 的 Caddy 同样只对回环入口提供 `/__tracebot/*` 代理，公网云端不暴露该代理；没有启动助手时工作台显示离线与连接设置，不伪造回复或自动调用模型。

## V2/V3 接口、数据表与边界

- 2026-12-31 已将 **V5 精简版（含 V3/V4 本机改造）**发布到现有腾讯云正式环境：主服务与旧客户端 sidecar JAR SHA-256 `062e471575eb592893576234bb8ab95ea7c0ecaa8085ba0e4be7c5238aba3012`，前端入口 `138188d66beebbb8eb2aaf0f2c4f2e3f5696feca8d3a947872aec88215233cec`；未提交、未推送源码。正式入口为 `http://101.34.207.232/`，既有受信客户端入口为 `https://127.0.0.1:18443/`。公网 HTTP 可查看工作台真实数据，但浏览器非安全上下文不能直连 Mac 本机 `127.0.0.1:8090` 排查助手，需从 18443 受信入口使用；云端学习模型默认未配置，仍可手动建计划。完整备份、真实库基线、迁移、回滚与限制见 [`docs/releases/2026-12-31-v5-cloud.md`](docs/releases/2026-12-31-v5-cloud.md)；历史 V2 记录见 [`docs/releases/2026-12-30-v2-cloud.md`](docs/releases/2026-12-30-v2-cloud.md)。
- 2026-12-31 已将 **V6（精简版 + 工作台管家）**发布到腾讯云正式环境：主服务与旧客户端 sidecar JAR SHA-256 `6c50f6e8cdec848a30f82442c8e3188e925d0849189567e132ffa703199d03d7`，前端入口 SHA-256 `3f5668103b39d05169e13e1e9f8967bcc5bfde1af30b340505cc0c2b2ef1211f`，公网顶部抽屉与 `/steward` 已上线并接入真实云端数据；云端管家网关仅监听 `127.0.0.1:19444`、经 `/api/steward/*` 同源暴露、复用工作台登录鉴权，模型通过 0600 私有配置接入并经真实只读查询验证。云端学习模型仍未配置，公网排查助手提示改用 `https://127.0.0.1:18443/assistant`。备份、数据基线、模型边界、验证与回滚见 [`docs/releases/2026-12-31-v6-cloud-steward.md`](docs/releases/2026-12-31-v6-cloud-steward.md)。
- 2026-12-31 修复排查助手连接并更新本机 18443 与公网静态：前端入口 SHA-256 `ccabfd01740daa189af7f5ab69915ef7e1a965c61890e9154e1276150b06186a`（`frontend/dist`、`backend/src/main/resources/static` 与云端公网静态 859 文件一致）；18443 Caddy 增加 `/__tracebot/* -> 127.0.0.1:8090`（`flush_interval -1`）与既有学习/管家路由，`setup-desktop-https.sh` 模板永久生成同一路由。云端 JAR、sidecar、Caddy、鉴权与数据库未改、未重启；备份及回滚见 [`docs/releases/2026-12-31-v7-assistant-proxy.md`](docs/releases/2026-12-31-v7-assistant-proxy.md)。
- 新增表：`learning_track`（旧学习关联：任务 ID、不透明笔记标识、下一步）、`learning_plan`、`learning_plan_step`（一句话学习计划与有序步骤，独立于项目/任务/旧关联）、`tracebot_config`（仅公开 HTTPS 入口）、`issue_tracebot_record`（人工确认回填摘要、结论、会话引用、状态前后与唯一幂等键）。`SchemaMigrator` 以 `CREATE TABLE/INDEX IF NOT EXISTS` 幂等升级；`backend/src/main/resources/schema.sql` 与 `docs/sql/schema.sql` 同步；旧库升级由 `LegacySchemaMigrationTest` 验证旧收件箱与旧学习关联行保留。
- V3 数据增量：原有 `inbox_task` 由 `SchemaMigrator` 补 `scheduled_date`、`category`、`completed_at` 三列，不改旧行；`/api/inbox` 仍返回未安排且未完成的旧记录，`/inbox` 页面入口改为重定向到 `/today?filter=unscheduled`，已安排记录按日期进 `/api/today` 独立任务分组；`POST/PUT /api/today/standalone`、`POST /api/today/standalone/{id}/complete|reopen|convert` 保持。
- 迁移约束：`schema.sql` 不得在建列前为新列建索引，依赖迁移列的索引统一在 `SchemaMigrator` 补列后 `CREATE INDEX IF NOT EXISTS`；避免旧 SQLite 库启动时先报 `no such column`。旧库隔离升级由 `LegacySchemaMigrationTest` 验证旧收件箱行与每日计划行保持不变。
- TraceBot：`/assistant` 为工作台内嵌原生页，复用本机 TraceBot 有效配置/模型/会话/SSE 接口，不弹窗；本机回环页面默认经同源 `/__tracebot` 代理访问 127.0.0.1:8090，显式非默认合法回环根仍兼容，旧 19390 等失效配置自动清理并回退同源；`local-entry.ts` 将当前键 `workbench.assistant.localEntry.v1` 作为权威配置，子路径/公网/凭据不成为 API 根，`tracebot-client.ts` 严格校验 JSON envelope、SSE 类型与非空配置，公网来源不请求 8090。主导航直达 `/assistant` 不强制关联问题，`/assistant?issue=:id` 与旧 `/issues/:id/trace` 兼容。`GET/PUT /api/tracebot/config`、`GET /api/issues/{id}/tracebot-preview`、`POST /api/issues/{id}/tracebot/backfill`、`GET /api/issues/{id}/tracebot/records` 保留。人工回填仍需勾选确认，同幂等键同内容返回重复标记、同键异内容冲突。
- 学习计划：`GET /api/learning-plans`、`GET /api/learning-plans/status`、`GET /api/learning-plans/{id}`、`POST /api/learning-plans/generate`、`POST /api/learning-plans`、`POST /api/learning-plans/{id}/delete`、`POST /api/learning-plans/{planId}/steps/{stepId}/complete|reopen`。生成返回预览且不落库、不创建项目/任务；保存只写 `learning_plan`/`learning_plan_step`；进度永远来自步骤 `completed_at`，撤销真实回退。模型只使用用户主动输入，密钥仅后端；旧学习关联 `GET/POST /api/learning-tracks` 等接口和任务派生进度保持。
- 工作台管家（V6 已在腾讯云公网和 Mac 18443 发布）：`GET /api/steward/health`、`POST /api/steward/chat`、`POST /api/steward/confirm` 由 `127.0.0.1:19444` 网关提供，固定白名单业务 API；本机 18443 固定调用本机 Magpie 并走 19080 隧道到腾讯云 sidecar，云端由 systemd `personal-workbench-steward` 以 0600 私有配置调用可达上游并访问云端主服务 `127.0.0.1:8080`。`/steward` 使用前端会话状态，不新增云端表。Caddy 仅新增精确 `/api/steward/*` 同源反代，未新增公网端口、未改鉴权；公网 HTTP 排查助手不直连 Mac 8090，问题卡片交接会提示使用 18443。
- 工作与搜索：需求创建支持 `statusOptionId`；需求、问题、任务关联使用可搜索选择器，不手填内部 ID；`Cmd/Ctrl+K` 与顶栏搜索在云端结果中按问题、需求、任务、项目、资源优先排序，可直达只读问题详情；原 `/requirements`、`/issues`、`/resources`、`/capabilities`、`/p/...` 及 AI MCP/CLI 契约保留。
- 授权边界：AI 工具箱仅读取当前用户有权访问的能力公开描述、项目摘要和既有评测入口/资源摘要，不扫描未授权目录、不保存密钥、不自动安装或调用外部工具，不另造评测平台。浏览器不能读取本机 Markdown；本地正文、路径和索引只在 Mac 授权目录桥接内使用，不上传到云端。

## 一期数据边界与验证

- 工作/学习 Markdown 正文、绝对路径、索引和本地资源路径只保存在 Mac 桌面端；云端关联仅使用不透明 UUID。桌面统一搜索默认仅查本机，勾选“搜索云端”才发送关键词。
- 知识库默认不提供资源管理/编辑/上传入口；已有资源记录与 `/api/resources` 数据保留，旧 `/resources` 只读兼容视图可按需打开/复制，敏感值默认遮盖。问题记录和任务详情属于云端结构化数据，填写时勿放入令牌、客户资料、完整日志或本地路径。
- 前端类型检查、构建与单测：`cd frontend && npm run build`、`npm test`（23 项通过）。本机网关单测：`node --test scripts/local/learning-gateway.test.mjs scripts/local/steward-gateway.test.mjs scripts/local/steward-reference.test.mjs`（35 项通过：学习 11、管家 16、本地指代追踪 8）。后端编译及测试：`cd backend && export JAVA_HOME=/Users/luyan/Library/Java/JavaVirtualMachines/corretto-17.0.19/Contents/Home && mvn -s maven-settings.xml -Dtest=LearningPlanServiceTest,LearningPlanAiGatewayTest,LegacySchemaMigrationTest,StandaloneTaskServiceTest,V2ServiceTest,WorkbenchExtensionServiceTest,IssueAiServiceTest,RequirementAiServiceTest,ApiTokenScopeIntegrationTest test`（28 项通过）；打包 `mvn -s maven-settings.xml -DskipTests package`。AI 包：`packages/workbench-{client,mcp,cli}` 内 `npm install && npm run build`。桌面壳测试：`cd desktop && node --test connection.test.js local-index.test.js security.test.js`；打包：`npm run pack`（本次用户已暂停 Mac 打包，不执行）。
- 浏览器验收（2026-12-30 精简版，临时 SQLite + 独立端口 `19573/19582` + 合成数据）：零项目零任务用真实本机模型 `opendesign/deepseek-v4.1-flash-1214` 生成、重新生成、编辑保存、刷新继续、完成/撤销，预览不落库；无模型配置与请求失败均保留输入并可手动建计划；旧无日期记录在“未安排”找回并安排今天、`/inbox` 重定向；`/resources` 只读兼容已有记录；旧 `learning_track` 派生 1/2 进度保留；`/assistant` 内嵌、无弹窗、无强制问题关联，旧 19390 键迁移及默认 8090 覆盖后经 Vite `/__tracebot` 连接本机 8090（只读）；1440/390、浅/深色无横向溢出，页面无应用控制台错误。未连接生产或云端，真实 Electron 桌面桥接未验收。
- 腾讯云只读验收（2026-12-31，V5 正式环境）：核对主服务/sidecar JAR、公共静态入口与 18443 链路哈希一致；正式库 `integrity_check=ok`，旧表行数前后一致，仅幂等补 `inbox_task` 三列并新增空的学习计划两表；未授权接口 401。真实浏览器在 `https://127.0.0.1:18443/` 完成 47 项只读断言，覆盖真实项目/任务/需求/空问题/旧资源/空学习计划、旧 `/inbox` 与 `/resources` 兼容、工作分区、旧 TraceBot 配置迁移与默认 8090 恢复、历史会话只读、1440/1024/390 与双主题、无业务写请求/无控制台错误/无横向溢出；只读前后 TraceBot 会话数均为 20。公网 HTTP 助手因浏览器安全上下文限制如实显示离线并保留设置入口，未开放代理。未发送真实排查消息、未调用模型、未执行 Electron 桌面端验收。
- 本机受信入口热修复（2026-12-31，未发布云端）：前端 13 项测试与 `npm run build` 通过；学习网关 11 项单测通过。真实浏览器在 18443 验证旧 19390 自动恢复并持久化 8090、历史会话只读、同页切换/刷新/断联重试，且真实 8090 会话数保持 20；在 `/learning` 使用真实 Magpie 从无敏感目标生成 4 个完整步骤预览，模型标识正确，刷新仍为已配置，计划保存数为 0，浏览器未直连 3425，控制台无错误。云端公网与主/sidecar 制品未变，真实数据库前后 21 张表计数完全一致。
- 工作台管家验收（2026-12-31，未发布云端）：隔离库 + 真实本机 Magpie 浏览器回归 64 项通过，覆盖多轮指代、范围切换、跨项目隔离、草稿修改取消、显式确认、问题与待办写入互链、未安排收件箱、防重/冲突/部分失败重试、站内 `/assistant?issue=:id` 交接（无弹窗、未发真实排查消息）、断连重试、双主题、1024/390 无横向溢出与控制台错误；正式 18443 只读 27 项验收通过，云端 21 张表只读前后计数与最新时间一致、公网静态/JAR 未变、真实 8090 会话数保持 20。完整边界与回滚见 [`docs/local-steward.md`](docs/local-steward.md)。
- 工作台管家首次试用优化（2026-12-31，未发布云端）：真实试用后修复项目序号/项目名查询丢范围、口述“确认”不执行现有草稿、点开原记录后追问“它”失去焦点、失败 Toast 遮挡抽屉输入框与窄屏新回复滚出视口；修复后隔离库 + 真实 Magpie 主流程 15 项、真实空查询、双主题 1440/1024/390 与抽屉/移动端流程全部通过；正式 18443 只读复验 27 项通过，未向真实数据送模、未写正式库、真实 8090 会话数不变。云端与 Mac 打包均未改动。
- 管家确定性指代与上下文恢复（2026-12-31，未发布云端）：新增本地 tracker（实体 + 按类型区分列表）、prompt 显式注入与引用 ID 校验；草稿关联改走同一解析并显示目标记录与所属项目；`sessionStorage` 跨刷新/无关路由恢复范围、关注、消息与 tracker，顶部“正在关注”条可清除关注。真实 Magpie + 隔离库浏览器回归 32 项通过（隔 5 轮以上“刚才第二个问题”、它状态、草稿目标、`/today` 与 `/knowledge` 刷新后抽屉/独立页恢复、1440/390 双主题）；正式 18443 只读复验 22 项通过，正式库 21 张表计数/最新时间与 8090 会话数保持 20 不变。
- V6 腾讯云发布验收（2026-12-31）：最终 JAR `6c50f6e8...` 与前端入口 `3f566810...` 已切换至主服务、旧客户端 sidecar 与公网静态；正式库 `integrity_check=ok`，21 张表计数与 20 个时间列最新时间与发布前基线一致，未写业务测试数据。云端管家模型 `configured=true`（`deepseek-v4.1-flash-1214`），公网真实浏览器 38 项通过（抽屉与独立页只读真实数据、项目/混合问法/空待办来源、原记录跳转与切范围会话、深色与 390px、公网 `/assistant` 引导、未配置横幅降级、无控制台/HTTP 错误）；18443 本机入口只读 22 项通过，学习与本机管家在线，真实 8090 会话数 20 不变。模型实测耗时与限制见 V6 发布记录。
- V7 排查助手同源代理验收（2026-12-31）：真实浏览器拦截并 abort 浏览器对 `http://127.0.0.1:8090/**` 的所有请求后，18443 `/assistant` 仍显示“本机已连接”、Skill 2、MCP 2 并只读加载历史会话；注入旧 19390 或失效 19399 配置后自动清理并恢复同源通道，刷新/切页仍在线；独立临时 Caddy + mock 验证 `/__tracebot/*` SSE 分块未缓冲（约 13/358/722 ms）；公网 `/assistant` 呈现友好入口引导与主按钮；云端静态入口哈希 `ccabfd01...` 与 18443 一致，云端 21 张表计数/最新时间及真实 8090 会话数均未变（本轮实际只读前后 21→21，未发送消息）。详见 [`docs/releases/2026-12-31-v7-assistant-proxy.md`](docs/releases/2026-12-31-v7-assistant-proxy.md)。

## 3. 登录

默认账号：`admin` / `admin123`（首次启动若用户不存在会自动创建）。

## 4. 备份

```bash
bash scripts/backup.sh
```

生成 `backup/yyyyMMdd/workbench-yyyyMMdd.db`（SQLite 数据库文件副本）与 `uploads-yyyyMMdd.tar.gz`。可用环境变量 `DB_FILE` 覆盖数据库文件路径。

## 常用快捷键

- `⌘K` / `Ctrl+K`：命令面板（跳转项目/任务、快捷动作）
- `Enter`（选中单行时）：编辑任务名
- `C`（表格未选中时）：新建任务
- `⌘E`（任务详情）：聚焦标题；`⌘S`：立即保存
- `Esc`：关闭弹层 / 退出沉浸模式

## 目录结构

```
docs/sql/          建库与演示数据脚本
backend/           Spring Boot 3（controller/service/mapper/entity/dto/config/common）
frontend/src/
  app/             入口、路由
  styles/          design tokens 与全局样式
  entities/        project / task / field / view（types、api、store）
  features/        table-view、board-view、view-toolbar、task-editor、command、shell
  shared/          ui 基础组件、lib（http、虚拟滚动、查询、日期等）
scripts/           前端构建、后端启动、备份脚本
uploads/           本地图片附件（运行时生成，按 yyyy/MM 分目录）
```
