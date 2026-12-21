import fs from 'node:fs'
import os from 'node:os'
import path from 'node:path'

export type CliConfig = {
  baseUrl: string
  sessionToken?: string
  apiToken?: string
}

const CONFIG_DIR = path.join(os.homedir(), '.config', 'personal-workbench')
const CONFIG_FILE = path.join(CONFIG_DIR, 'config.json')

export function loadConfig(): CliConfig {
  const fromFile: CliConfig = fs.existsSync(CONFIG_FILE)
    ? (JSON.parse(fs.readFileSync(CONFIG_FILE, 'utf8')) as CliConfig)
    : { baseUrl: 'http://127.0.0.1:8080' }
  return {
    baseUrl: process.env.WORKBENCH_BASE_URL ?? fromFile.baseUrl,
    sessionToken: fromFile.sessionToken,
    apiToken: process.env.WORKBENCH_API_TOKEN ?? fromFile.apiToken,
  }
}

export function saveConfig(config: CliConfig): void {
  fs.mkdirSync(CONFIG_DIR, { recursive: true, mode: 0o700 })
  fs.writeFileSync(CONFIG_FILE, JSON.stringify(config, null, 2) + '\n', { mode: 0o600 })
}

export function configPath(): string {
  return CONFIG_FILE
}

export function activeToken(config: CliConfig): string {
  const token = process.env.WORKBENCH_API_TOKEN ?? config.apiToken ?? config.sessionToken
  if (!token) {
    throw new Error(`未配置令牌，请先 workbench-cli login 与 workbench-cli token create（配置：${CONFIG_FILE}）`)
  }
  return token
}