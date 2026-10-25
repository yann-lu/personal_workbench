import type { ID } from '@/shared/types'

/** 转盘列表项（含最近一次抽取结果，供切换器展示） */
export interface Wheel {
  id: ID
  name: string
  itemCount: number
  lastSpinAt: string | null
  lastSpinTitle: string | null
}

/** 转盘参与任务条目 */
export interface WheelItem {
  id: ID
  taskId: ID
  title: string
}

/** 转盘抽取记录（标题与参与列表为抽取时刻快照） */
export interface WheelRecord {
  id: ID
  taskId: ID
  taskTitle: string
  itemCount: number
  items: string[]
  createdAt: string
}

/** 转盘详情（参与任务 + 最近 50 条记录） */
export interface WheelDetail {
  id: ID
  name: string
  items: WheelItem[]
  records: WheelRecord[]
}
