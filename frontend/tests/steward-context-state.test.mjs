import test from 'node:test'
import assert from 'node:assert/strict'
import {
  appendTrackerRecords,
  emptyStewardTracker,
  focusBelongsToScope,
  isContextNeutralRoute,
  latestTrackerPreviousRefs,
  loadStewardPersisted,
  normalizeStewardTracker,
} from '../src/features/steward/context-state.ts'

const draft = {
  draftId: 'draft-12345678',
  kind: 'todo',
  title: '跟进第二条（虚构）',
  details: null,
  projectId: 1,
  projectName: '会员中心（虚构）',
  related: { kind: 'issue', id: 202, title: '退款问题（虚构）', href: '/issues/202' },
  dueDate: '2027-01-01',
  category: 'followup',
}

test('旧 v1 会话存储无损兼容，并补齐空追踪与关注状态', () => {
  const legacy = {
    scopeKey: 'project:1',
    sessions: {
      'project:1': {
        messages: [
          { id: 'u1', role: 'user', text: '查问题', createdAt: '2026-12-31T00:00:00Z', status: 'ok' },
          { id: 'a1', role: 'assistant', text: '', createdAt: '2026-12-31T00:00:00Z', status: 'loading' },
        ],
      },
    },
    drafts: {
      'project:1': { draft, status: 'confirming', attempted: true },
    },
  }
  const restored = loadStewardPersisted(JSON.stringify(legacy))
  assert.equal(restored.scopeKey, 'project:1')
  assert.equal(restored.sessions['project:1'].messages.length, 2)
  assert.equal(restored.sessions['project:1'].messages[1].status, 'error')
  assert.match(restored.sessions['project:1'].messages[1].error, /刷新时中断/)
  assert.equal(restored.drafts['project:1'].status, 'failed')
  assert.equal(restored.drafts['project:1'].attempted, true)
  assert.deepEqual(restored.trackers, {})
  assert.equal(restored.focus, null)
})

test('范围、关注记录与实体追踪随会话一起刷新恢复', () => {
  const tracker = {
    version: 1,
    turn: 6,
    entities: [
      { kind: 'issue', id: 201, title: '会员卡问题（虚构）', projectId: 1, projectName: '会员中心（虚构）', sourceTurn: 2 },
    ],
    lists: [
      {
        listId: 'issues-1',
        kind: 'issue',
        label: '未解决问题',
        projectId: 1,
        projectName: '会员中心（虚构）',
        turn: 2,
        items: [
          { kind: 'issue', id: 201, title: '会员卡问题（虚构）', projectId: 1, projectName: '会员中心（虚构）' },
          { kind: 'issue', id: 202, title: '退款问题（虚构）', projectId: 1, projectName: '会员中心（虚构）' },
        ],
      },
      {
        listId: 'requirements-1',
        kind: 'requirement',
        label: '需求记录',
        projectId: 1,
        projectName: '会员中心（虚构）',
        turn: 5,
        items: [
          { kind: 'requirement', id: 301, title: '退款需求（虚构）', projectId: 1, projectName: '会员中心（虚构）' },
        ],
      },
    ],
  }
  const persisted = {
    scopeKey: 'project:1',
    sessions: {},
    drafts: {},
    trackers: { 'project:1': tracker },
    focus: {
      kind: 'issue',
      id: 202,
      title: '退款问题（虚构）',
      status: '排查中',
      href: '/issues/202',
      projectId: 1,
      projectName: '会员中心（虚构）',
    },
  }
  const restored = loadStewardPersisted(JSON.stringify(persisted))
  assert.equal(restored.scopeKey, 'project:1')
  assert.equal(restored.focus.kind, 'issue')
  assert.equal(restored.focus.id, 202)
  assert.equal(restored.focus.title, '退款问题（虚构）')
  assert.equal(restored.trackers['project:1'].turn, 6)
  assert.equal(restored.trackers['project:1'].lists[0].items[1].id, 202)
  assert.deepEqual(latestTrackerPreviousRefs(restored.trackers['project:1']), [
    { kind: 'requirement', id: 301 },
  ])
})

test('无关路由不重置管家上下文，关注记录只随归属范围保留', () => {
  for (const name of ['steward', 'today', 'knowledge', 'work', 'learning', 'toolbox']) {
    assert.equal(isContextNeutralRoute(name), true, name)
  }
  assert.equal(isContextNeutralRoute('issue-detail'), false)
  assert.equal(isContextNeutralRoute('requirements'), false)
  assert.equal(focusBelongsToScope({ kind: 'issue', id: 1, projectId: 1 }, 1), true)
  assert.equal(focusBelongsToScope({ kind: 'issue', id: 1, projectId: 1 }, 2), false)
  assert.equal(focusBelongsToScope({ kind: 'issue', id: 1, projectId: null }, null), true)
})

test('确认写入后的新记录追加到追踪实体且兼容旧追踪字段', () => {
  const before = {
    version: 1,
    turn: 3,
    entities: [
      { kind: 'issue', id: 201, title: '旧记录（虚构）', projectId: 1, projectName: '会员中心（虚构）', sourceTurn: 2 },
    ],
    lists: [],
    ignored: true,
  }
  const normalized = normalizeStewardTracker(before)
  assert.equal(Object.hasOwn(normalized, 'ignored'), false)
  const after = appendTrackerRecords(normalized, [
    { kind: 'task', id: 202, title: '新跟进（虚构）', projectId: 1, projectName: '会员中心（虚构）' },
  ])
  assert.equal(after.turn, 4)
  assert.equal(after.entities.at(-1).kind, 'task')
  assert.equal(after.entities.at(-1).sourceTurn, 4)
  assert.deepEqual(normalizeStewardTracker(null), emptyStewardTracker())
})
