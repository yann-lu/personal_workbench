export interface InboxItem {
  id: string
  title: string
  done: boolean
  convertedProjectId: string | null
  convertedTaskId: string | null
  createdAt: string
}
