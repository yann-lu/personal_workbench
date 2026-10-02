import type { ID, TagColor } from '@/shared/types'

export interface Project {
  id: ID
  name: string
  icon: string | null
  color: TagColor | null
  sort: number
  archived: boolean
  createdAt: string
  updatedAt: string
}

export interface ProjectInput {
  name: string
  icon?: string | null
  color?: TagColor | null
}
