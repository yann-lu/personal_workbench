const { contextBridge, ipcRenderer } = require('electron')

/**
 * 只向页面暴露三个本地能力：环境信息、扫描、安装。
 * 页面拿不到任意文件系统 API，写入范围由主进程按配置白名单校验。
 */
contextBridge.exposeInMainWorld('workbenchDesktop', {
  info: () => ipcRenderer.invoke('desktop:info'),
  scan: () => ipcRenderer.invoke('desktop:scan'),
  scanMagpie: () => ipcRenderer.invoke('desktop:scan-magpie'),
  install: (request) => ipcRenderer.invoke('desktop:install', request),
  localRoots: () => ipcRenderer.invoke('desktop:local-roots'),
  localAddRoot: (kind, excludes) => ipcRenderer.invoke('desktop:local-add-root', kind, excludes),
  localSetExcludes: (id, excludes) => ipcRenderer.invoke('desktop:local-excludes', id, excludes),
  localRemoveRoot: (id) => ipcRenderer.invoke('desktop:local-remove-root', id),
  localSearch: (query, kind) => ipcRenderer.invoke('desktop:local-search', query, kind),
  localRecent: () => ipcRenderer.invoke('desktop:local-recent'),
  localOpen: (id) => ipcRenderer.invoke('desktop:local-open', id),
  localTree: (rootId) => ipcRenderer.invoke('desktop:local-tree', rootId),
  localRead: (id) => ipcRenderer.invoke('desktop:local-read', id),
  localSave: (id, content, expectedMtimeMs) => ipcRenderer.invoke('desktop:local-save', id, content, expectedMtimeMs),
  localCreateNote: (rootId, relativeDir, title, content) => ipcRenderer.invoke('desktop:local-create-note', rootId, relativeDir, title, content),
  localCreateFolder: (rootId, relativePath) => ipcRenderer.invoke('desktop:local-create-folder', rootId, relativePath),
  localResources: () => ipcRenderer.invoke('desktop:local-resources'),
  localAddResource: (details) => ipcRenderer.invoke('desktop:local-add-resource', details),
  localRemoveResource: (id) => ipcRenderer.invoke('desktop:local-remove-resource', id),
  localOpenResource: (id) => ipcRenderer.invoke('desktop:local-open-resource', id),
})
