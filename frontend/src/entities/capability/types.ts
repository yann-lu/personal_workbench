/** 能力库：MCP / Skill / Function Calling 的统一记录 */

export type CapabilityType = 'mcp' | 'skill' | 'function'
export type CapabilityStatus = 'inbox' | 'trying' | 'using' | 'archived'

export interface Capability {
  id: string
  type: CapabilityType
  name: string
  summary: string
  description: string
  sourceUrl: string
  installCommand: string
  content: string
  meta: Record<string, unknown>
  tags: string[]
  status: CapabilityStatus
  favorite: boolean
  sourcePath: string | null
  lastInstallTarget: string | null
  lastInstalledAt: string | null
  createdAt: string
  updatedAt: string
}

export interface SaveCapabilityRequest {
  type: CapabilityType
  name: string
  summary?: string
  description?: string
  sourceUrl?: string
  installCommand?: string
  content?: string
  meta?: Record<string, unknown> | null
  tags?: string[]
  status?: CapabilityStatus
  favorite?: boolean
  sourcePath?: string
}

/** 从本地文件/目录解析出的导入候选 */
export interface ImportCandidate {
  type: CapabilityType
  name: string
  summary?: string
  description?: string
  sourceUrl?: string
  installCommand?: string
  content?: string
  meta?: Record<string, unknown>
  tags?: string[]
  sourcePath?: string
}

export interface CapabilityImportResult {
  created: number
  skipped: number
}

export interface InstallRequest {
  type: CapabilityType
  name: string
  content: string
  targetKey: string
  sourcePath?: string | null
  dryRun: boolean
}

export interface InstallResult {
  targetPath: string
  files: string[]
  preview: string
  backupPaths: string[]
  written: boolean
}

export interface DesktopTarget {
  key: string
  name: string
  path: string
  types: CapabilityType[]
}

export interface DesktopInfo {
  version: string
  platform: string
  magpieAvailable?: boolean
  targets: DesktopTarget[]
  scanDirs: string[]
}
