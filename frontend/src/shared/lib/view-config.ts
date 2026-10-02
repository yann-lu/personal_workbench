import type { ViewConfig } from '@/shared/types'

export function defaultViewConfig(): ViewConfig {
  return {
    groupBy: null,
    groupCollapsed: [],
    sorts: [],
    filters: { conjunction: 'and', conditions: [] },
    visibleFields: null,
    fieldWidths: {},
    board: { groupFieldId: null, cardFields: [] },
    density: 'comfortable',
    showSubtaskCount: false,
  }
}

export function normalizeConfig(raw: Partial<ViewConfig> | null | undefined): ViewConfig {
  const base = defaultViewConfig()
  if (!raw) return base
  return {
    ...base,
    ...raw,
    sorts: raw.sorts ?? [],
    filters: raw.filters ?? { conjunction: 'and' as const, conditions: [] },
    groupCollapsed: raw.groupCollapsed ?? [],
    visibleFields: raw.visibleFields ?? null,
    fieldWidths: raw.fieldWidths ?? {},
    board: { ...base.board, ...(raw.board ?? {}) },
  }
}

export function cloneConfig(config: ViewConfig): ViewConfig {
  return JSON.parse(JSON.stringify(config)) as ViewConfig
}
