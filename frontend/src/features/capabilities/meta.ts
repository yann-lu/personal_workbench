import type { TagColor } from '@/shared/types'
import type { CapabilityStatus, CapabilityType } from '@/entities/capability/types'

export const TYPE_META: Record<CapabilityType, { label: string; color: TagColor }> = {
  mcp: { label: 'MCP', color: 'blue' },
  skill: { label: 'Skill', color: 'purple' },
  function: { label: 'Function', color: 'teal' },
}

export const STATUS_META: Record<CapabilityStatus, { label: string; color: TagColor }> = {
  inbox: { label: '待整理', color: 'gray' },
  trying: { label: '试用中', color: 'amber' },
  using: { label: '常用', color: 'green' },
  archived: { label: '归档', color: 'gray' },
}

export const TYPE_OPTIONS: CapabilityType[] = ['mcp', 'skill', 'function']
export const STATUS_OPTIONS: CapabilityStatus[] = ['inbox', 'trying', 'using', 'archived']
