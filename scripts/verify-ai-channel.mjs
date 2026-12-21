#!/usr/bin/env node
/** 入口：转调 packages/workbench-mcp/verify-channel.mjs（需在已启动的隔离后端上运行） */
import { spawnSync } from 'node:child_process'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..')
const verify = path.join(root, 'packages/workbench-mcp/verify-channel.mjs')
const r = spawnSync(process.execPath, [verify], {
  stdio: 'inherit',
  env: process.env,
  cwd: path.join(root, 'packages/workbench-mcp'),
})
process.exit(r.status ?? 1)