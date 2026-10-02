import type { ID, ViewConfig, ViewType } from '@/shared/types'

export interface View {
  id: ID
  projectId: ID
  name: string
  type: ViewType
  config: ViewConfig
  sort: number
  createdAt: string
}

export interface ViewInput {
  name: string
  type: ViewType
  config?: ViewConfig
}
