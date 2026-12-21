## Why

本机最新版支持问题、需求、MCP 和 CLI，腾讯云在用数据库为旧版 SQLite，现有服务缺少上述接口。需要本地单命令启动并访问同一份云端数据。

## What Changes

- 提供 macOS 压缩包，含前后端、启动与停止命令、外部配置、AI 工具和说明。
- 默认通过 SSH 访问云端同机运行的新版工作台，复用实际 SQLite 文件和上传目录。另可显式选择本地独立 SQLite。
- 补齐旧库迁移并校验，在隔离数据上验收新功能。

## Capabilities

### New Capabilities

- `cloud-workbench` 让本机浏览器与 AI 工具访问同一个云端工作台，保留离线方式。

### Modified Capabilities

## Impact

涉及后端迁移、构建与启动脚本、运行配置和使用说明。云端新增独立回环监听服务，需确认写入授权，保留原有服务与端口。
