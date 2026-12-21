import type { IssueDetail, RecordIssueResult } from '@personalworkbench/client'

export function printJson(value: unknown): void {
  console.log(JSON.stringify(value, null, 2))
}

export function printIssue(detail: IssueDetail, created?: boolean): void {
  const row = detail.issue
  const flag = created === undefined ? '' : created ? ' [新建]' : ' [幂等命中]'
  console.log(`#${row.id}${flag} ${row.title} (${row.status}) ×${row.occurrenceCount}`)
  if (row.systemName) console.log(`  系统: ${row.systemName}`)
  if (detail.timeline.length) {
    console.log('  时间线:')
    for (const entry of detail.timeline.slice(-5)) {
      console.log(`    - [${entry.kind}] ${entry.content}`)
    }
  }
}