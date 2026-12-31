# Personal Workbench Desktop (Mac)

Electron 桌面壳加载固定 HTTPS 来源，并在本机提供 Markdown 目录索引与授权目录内编辑、本机资源入口和已有能力库桥接。默认没有可信来源、目录授权或能力库文件访问权限。

## 启动与配置

```bash
cd desktop
npm install
npm start
```

首次运行会生成 `~/.workbench-desktop.json`。请在本机编辑，填写自己控制的工作台 HTTPS 地址；`trustedOrigin` 必须与 `cloudUrl` 的来源完全一致。不知道可信域名时保持空值，桌面壳只显示配置提示页。

```json
{
  "cloudUrl": "https://workbench.example.com/",
  "trustedOrigin": "https://workbench.example.com/",
  "capabilityAccessEnabled": false,
  "allowedRoots": [],
  "scanDirs": []
}
```

上述域名仅为配置格式示例，不是预设可信站点。旧版配置中的 HTTP 地址不会加载。窗口导航和 IPC 均校验固定来源与主页面；跨来源页面无法调用本地桥接。默认拒绝网页权限请求；系统浏览器外链保留 HTTPS，并仅为 TraceBot 本机入口增加 `localhost`、`127.0.0.1`、`[::1]` 的显式回环 HTTP，非回环 HTTP、仿冒地址、凭据和危险协议仍拒绝。

加载失败（网络错误）或主文档返回 5xx（例如隧道断开时本机反代的 502）时，窗口会切换到本地“正在连接工作台”提示页，主进程每 2 秒探测入口，恢复后自动重新加载工作台；无需手动刷新或重启桌面壳。

## 本地 Markdown

在「本地笔记」页面先选择工作或学习目录。系统目录选择器是唯一新增授权入口，网页不能指定路径。每个目录可配置按相对路径匹配的排除规则；隐藏项和符号链接不纳入索引。页面提供目录树，右侧使用 md-editor-v3 阅读/分屏/编辑（保存写回原 `.md` 文件，原子写入并可选 mtime 冲突提示）、新建笔记/文件夹；搜索与统一搜索仍按修改时间和大小增量更新索引。所有文件操作只接受不透明 ID，并在读写前重新核验真实路径仍在授权目录内。

授权与正文索引缓存在 Electron 用户数据目录的 `local-markdown-index.json`；显式保存或新建时才会写回授权目录内的原文件。撤销目录授权时同步删除对应索引。本机资源入口由文件选择器单独授权，路径也只保存在本机。返回页面的结果包含相对路径、标题和短片段，不返回绝对路径；云端 API 不保存索引、本地查询、正文或本地资源路径。

桌面端统一搜索默认只搜索本地；明确勾选“搜索云端”后才发送关键词。普通浏览器和手机没有本地桥接，会显示明确的不可用状态。

## 能力库旧桥接

能力库的本地扫描、Magpie 同步与安装默认关闭。确需使用时，在本机配置中显式设置 `capabilityAccessEnabled: true`，同时配置 `allowedRoots`、`scanDirs` 和安装 `targets`；安装前仍有系统确认和备份。旧配置即使含宽泛路径，未设置该开关也不会自动开放文件访问。

## 验证与打包

```bash
node --test local-index.test.js  # 仅使用临时样本目录
npm run pack                     # 生成未签名 .app
npm run dist                     # 生成 .dmg
```

分发给别人需要 Apple Developer 证书和公证。配置真实可信域名后，还应在桌面窗口实测授权与搜索流程。
