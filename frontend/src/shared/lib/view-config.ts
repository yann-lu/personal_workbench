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
    calendar: { dateFieldId: null },
    density: 'comfortable',
    showSubtaskCount: false,
  }
}

export function normalizeConfig(raw: Partial<ViewConfig> | null | undefined): ViewConfig {
  const base = defaultViewConfig()
  // raw 为 null/undefined（如后端 config_json 为 NULL 时 view.config 反序列化为 null）按空对象处理，
  // 走完整合并路径，保证 calendar/board 等缺省字段齐全
  const src: Partial<ViewConfig> = raw ?? {}
  return {
    ...base,
    ...src,
    sorts: src.sorts ?? [],
    filters: src.filters ?? { conjunction: 'and' as const, conditions: [] },
    groupCollapsed: src.groupCollapsed ?? [],
    visibleFields: src.visibleFields ?? null,
    fieldWidths: src.fieldWidths ?? {},
    board: { ...base.board, ...(src.board ?? {}) },
    calendar: { ...base.calendar, ...(src.calendar ?? {}) },
  }
}

export function cloneConfig(config: ViewConfig): ViewConfig {
  return JSON.parse(JSON.stringify(config)) as ViewConfig
}
