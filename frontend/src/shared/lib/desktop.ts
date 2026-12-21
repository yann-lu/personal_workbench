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
  localTree(rootId: string): Promise<LocalTree>
  localRead(id: string): Promise<LocalNote>
  localSave(
    id: string,
    content: string,
    expectedMtimeMs?: number | null,
  ): Promise<LocalSaveResult>
  localCreateNote(
    rootId: string,
    relativeDir: string,
    title: string,
    content?: string,
  ): Promise<LocalNoteCreated>
  localCreateFolder(rootId: string, relativePath: string): Promise<{ relativePath: string }>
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

export interface LocalTreeNode {
  type: 'folder' | 'file'
  name: string
  relativePath: string
  title?: string
  mtime?: string
  mtimeMs?: number
  id?: string
  children?: LocalTreeNode[]
}

export interface LocalTree {
  rootId: string
  rootName: string
  kind: 'work' | 'study'
  children: LocalTreeNode[]
}

export interface LocalNote {
  id: string
  content: string
  title: string
  relativePath: string
  root: string
  rootId: string
  mtimeMs: number
  size: number
  updatedAt: string
}

export interface LocalSaveResult {
  stale: boolean
  mtimeMs: number
  updatedAt: string
  title?: string
}

export interface LocalNoteCreated {
  id: string
  relativePath: string
  title: string
}

export function getDesktopBridge(): DesktopBridge | null {
  const bridge = (window as unknown as { workbenchDesktop?: DesktopBridge }).workbenchDesktop
  return bridge ?? null
}

export function hasDesktopBridge(): boolean {
  return getDesktopBridge() !== null
}
