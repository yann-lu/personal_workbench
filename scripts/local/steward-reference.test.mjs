import test from 'node:test'
import assert from 'node:assert/strict'
import {
  advanceTracker,
  detectReferenceIntent,
  emptyTracker,
  resolveReferenceIntent,
  trackerSummary,
  validateTracker,
} from './steward-reference.mjs'

function item(kind, id, title, projectId = null, projectName = null) {
  return { kind, id, title, projectId, projectName }
}

test('序号和名词指代优先匹配对应类型的最近列表', () => {
  let tracker = emptyTracker()
  tracker = advanceTracker(tracker, {
    sourceTurn: 1,
    entities: [
      item('issue', 201, '会员卡问题一（虚构）', 1, '会员中心（虚构）'),
      item('issue', 202, '退款问题二（虚构）', 1, '会员中心（虚构）'),
    ],
    lists: [{
      kind: 'issue',
      label: '未解决问题',
      projectId: null,
      items: [
        item('issue', 201, '会员卡问题一（虚构）', 1, '会员中心（虚构）'),
        item('issue', 202, '退款问题二（虚构）', 1, '会员中心（虚构）'),
      ],
    }],
  })
  tracker = advanceTracker(tracker, {
    sourceTurn: 2,
    entities: [
      item('requirement', 101, '会员卡需求一（虚构）', 1, '会员中心（虚构）'),
      item('requirement', 102, '退款需求二（虚构）', 1, '会员中心（虚构）'),
    ],
    lists: [{
      kind: 'requirement',
      label: '需求记录',
      projectId: null,
      items: [
        item('requirement', 101, '会员卡需求一（虚构）', 1, '会员中心（虚构）'),
        item('requirement', 102, '退款需求二（虚构）', 1, '会员中心（虚构）'),
      ],
    }],
  })

  const issue = resolveReferenceIntent(detectReferenceIntent('刚才第二个问题进展'), { tracker })
  assert.equal(issue.status, 'resolved')
  assert.equal(issue.candidate.kind, 'issue')
  assert.equal(issue.candidate.id, 202)
  assert.equal(issue.listLabel, '未解决问题')

  const requirement = resolveReferenceIntent(detectReferenceIntent('排第二的那个需求'), { tracker })
  assert.equal(requirement.status, 'resolved')
  assert.equal(requirement.candidate.kind, 'requirement')
  assert.equal(requirement.candidate.id, 102)

  const latest = resolveReferenceIntent(detectReferenceIntent('第二个'), { tracker })
  assert.equal(latest.candidate.kind, 'requirement')
  assert.equal(latest.candidate.id, 102)

  const chinese = resolveReferenceIntent(detectReferenceIntent('第三项'), {
    tracker,
    focus: {
      kind: 'issue',
      id: 201,
      title: '会员卡问题一（虚构）',
      projectId: 1,
      projectName: '会员中心（虚构）',
    },
  })
  assert.equal(chinese.status, 'none')
  assert.equal(chinese.reason, 'out-of-range')
})

test('没有对应类型列表时明确拒绝跨类型套序号', () => {
  const tracker = advanceTracker(emptyTracker(), {
    sourceTurn: 1,
    lists: [{
      kind: 'issue',
      label: '未解决问题',
      items: [
        item('issue', 201, '会员卡问题一（虚构）'),
        item('issue', 202, '退款问题二（虚构）'),
      ],
    }],
  })
  const result = resolveReferenceIntent(detectReferenceIntent('第二个需求现在什么状态'), { tracker })
  assert.equal(result.status, 'none')
  assert.equal(result.reason, 'type-mismatch')
  assert.match(result.prompt, /不会把这条列表的序号套到需求上/)
})

test('项目范围内“这个项目”解析为当前范围项目，工作台范围不瞎猜', () => {
  const projects = [
    { id: 1, name: '星河示例项目' },
    { id: 2, name: '雾岛示例项目' },
  ]
  const inScope = resolveReferenceIntent(detectReferenceIntent('这个项目里有哪些没解决的问题？'), {
    tracker: emptyTracker(),
    projects,
    scopeProjectId: 2,
  })
  assert.equal(inScope.status, 'resolved')
  assert.equal(inScope.candidate.kind, 'project')
  assert.equal(inScope.candidate.id, 2)
  assert.equal(inScope.candidate.title, '雾岛示例项目')

  const workspace = resolveReferenceIntent(detectReferenceIntent('这个项目里有哪些没解决的问题？'), {
    tracker: emptyTracker(),
    projects,
    scopeProjectId: null,
  })
  assert.equal(workspace.status, 'none')
  assert.equal(workspace.reason, 'no-entity')
})

test('间隔多轮交叉查询后仍保留对应类型的最近列表', () => {
  let tracker = advanceTracker(emptyTracker(), {
    sourceTurn: 1,
    lists: [{
      kind: 'issue',
      label: '未解决问题',
      items: [
        item('issue', 201, '会员卡问题一（虚构）', 1),
        item('issue', 202, '退款问题二（虚构）', 1),
      ],
    }],
  })
  const titles = ['需求', '待办', '项目', '需求', '待办', '需求']
  const kinds = ['requirement', 'todo', 'project', 'requirement', 'todo', 'requirement']
  for (let index = 0; index < 6; index += 1) {
    tracker = advanceTracker(tracker, {
      sourceTurn: index + 2,
      lists: [{
        kind: kinds[index],
        label: `${titles[index]}列表`,
        items: [item(kinds[index] === 'todo' ? 'task' : kinds[index], 900 + index, `${titles[index]}${index}（虚构）`)],
      }],
    })
  }
  assert.equal(tracker.turn, 7)
  const result = resolveReferenceIntent(detectReferenceIntent('刚才第二个问题进展'), { tracker })
  assert.equal(result.status, 'resolved')
  assert.equal(result.candidate.id, 202)
  assert.equal(result.listLabel, '未解决问题')
})

test('跨类型多候选不猜测并列出候选', () => {
  const tracker = {
    version: 1,
    turn: 5,
    entities: [
      { kind: 'issue', id: 201, title: '会员卡问题（虚构）', projectId: 1, projectName: '会员中心（虚构）', sourceTurn: 5 },
      { kind: 'requirement', id: 101, title: '会员卡需求（虚构）', projectId: 1, projectName: '会员中心（虚构）', sourceTurn: 5 },
    ],
    lists: [],
  }
  const result = resolveReferenceIntent(detectReferenceIntent('它现在什么状态'), { tracker })
  assert.equal(result.status, 'ambiguous')
  assert.equal(result.candidates.length, 2)
  assert.match(result.prompt, /可能指多条记录/)
  assert.deepEqual(result.candidates.map((candidate) => candidate.kind), ['issue', 'requirement'])
})

test('focus 优先于旧列表，上一项按同一列表解析', () => {
  const tracker = advanceTracker(emptyTracker(), {
    sourceTurn: 1,
    lists: [{
      kind: 'issue',
      label: '未解决问题',
      items: [
        item('issue', 201, '会员卡问题一（虚构）'),
        item('issue', 202, '退款问题二（虚构）'),
      ],
    }],
  })
  const focus = {
    kind: 'issue',
    id: 202,
    title: '退款问题二（虚构）',
    projectId: null,
    projectName: null,
  }
  const pronoun = resolveReferenceIntent(detectReferenceIntent('它现在什么状态'), { tracker, focus })
  assert.equal(pronoun.candidate.id, 202)
  const previous = resolveReferenceIntent(detectReferenceIntent('上一个进展'), { tracker, focus })
  assert.equal(previous.candidate.id, 201)
})

test('追踪状态拒绝未知字段、超限、超轮次与跨轮实体', () => {
  assert.throws(
    () => validateTracker({ ...emptyTracker(), sql: 'select 1' }),
    /不支持的字段/,
  )
  assert.throws(
    () => validateTracker({ ...emptyTracker(), entities: Array.from({ length: 25 }, (_, index) => ({
      kind: 'issue',
      id: index + 1,
      title: '虚构问题',
      projectId: null,
      projectName: null,
      sourceTurn: 0,
    })) }),
    /会话实体列表无效/,
  )
  assert.throws(
    () => validateTracker({
      version: 1,
      turn: 2,
      entities: [{ kind: 'issue', id: 1, title: '虚构问题', sourceTurn: 3 }],
      lists: [],
    }),
    /轮次超过/,
  )
})

test('本地追踪结构与摘要受控，显式注入模型时不膨胀', () => {
  const chinese = '这是一个用于验证本地上下文注入长度的虚构中文记录标题，不代表任何真实事项或生产数据。'
  let tracker = emptyTracker()
  const entities = Array.from({ length: 24 }, (_, index) => item(
    index % 2 ? 'issue' : 'requirement',
    1000 + index,
    chinese,
    1,
    '用于长度验证的虚构项目名称',
  ))
  tracker = advanceTracker(tracker, {
    sourceTurn: 1,
    entities,
    lists: Array.from({ length: 6 }, (_, index) => ({
      kind: index % 2 ? 'issue' : 'requirement',
      label: '虚构列表',
      items: Array.from({ length: 12 }, (_, itemIndex) => item(
        'issue',
        2000 + itemIndex,
        `${index}-${itemIndex}-${chinese}`,
        1,
        '用于长度验证的虚构项目名称',
      )),
    })),
  })
  const normalized = validateTracker(tracker)
  assert.equal(normalized.entities.length, 24)
  assert.equal(normalized.lists.length, 6)
  assert.ok(Buffer.byteLength(JSON.stringify(normalized)) < 64 * 1024)
  const summary = trackerSummary(normalized)
  assert.equal(summary.entities.length, 10)
  assert.equal(summary.lists.length, 5)
  assert.ok(Buffer.byteLength(JSON.stringify(summary)) < 20 * 1024)
})
