import type {
  DesktopInfo,
  ImportCandidate,
  InstallRequest,
  InstallResult,
} from '@/entities/capability/types'

/** Mac 桌面壳通过 preload 注入的本地能力桥（网页版不存在） */
export interface DesktopBridge {
  info(): Promise<DesktopInfo>
  scan(): Promise<ImportCandidate[]>
  scanMagpie(): Promise<ImportCandidate[]>
  install(req: InstallRequest): Promise<InstallResult>
  localRoots(): Promise<LocalRoot[]>
  localAddRoot(kind: 'work' | 'study', excludes: string[]): Promise<LocalRoot | null>
  localSetExcludes(id: string, excludes: string[]): Promise<LocalRoot>
  localRemoveRoot(id: string): Promise<void>
  localSearch(query: string, kind?: 'work' | 'study'): Promise<LocalHit[]>
  localRecent(): Promise<LocalHit[]>
  localOpen(id: string): Promise<void>
  localResources(): Promise<LocalResource[]>
  localAddResource(details: Omit<LocalResource, 'id' | 'fileName'>): Promise<LocalResource | null>
  localRemoveResource(id: string): Promise<void>
  localOpenResource(id: string): Promise<void>
}

export interface LocalResource {
  id: string
  name: string
  description: string
  category: string
  tags: string
  projectId: number | null
  fileName: string
}

export interface LocalRoot {
  id: string
  name: string
  kind: 'work' | 'study'
  excludes: string[]
}

export interface LocalHit {
  id: string
  title: string
  kind: 'work' | 'study'
  root: string
  relativePath: string
  updatedAt: string
  excerpt?: string
}

export function getDesktopBridge(): DesktopBridge | null {
  const bridge = (window as unknown as { workbenchDesktop?: DesktopBridge }).workbenchDesktop
  return bridge ?? null
}

export function hasDesktopBridge(): boolean {
  return getDesktopBridge() !== null
}
