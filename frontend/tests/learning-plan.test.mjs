import test from 'node:test'
import assert from 'node:assert/strict'
import {
  currentLearningStep,
  nextLearningStep,
  planProgressPercent,
} from '../src/features/learning/learning-plan.ts'

const steps = [
  { id: 11, title: '定义指标', action: '写指标卡', acceptance: '有 5 个指标', done: false, completedAt: null },
  { id: 12, title: '编写用例', action: '写用例', acceptance: '有 10 条用例', done: false, completedAt: null },
  { id: 13, title: '运行评测', action: '执行评测', acceptance: '生成报告', done: false, completedAt: null },
]

test('当前一步和下一步始终取真实未完成顺序', () => {
  assert.equal(currentLearningStep(steps)?.id, 11)
  assert.equal(nextLearningStep(steps)?.id, 12)

  const afterFirst = steps.map((step, index) => ({ ...step, done: index === 0, completedAt: index === 0 ? 'now' : null }))
  assert.equal(currentLearningStep(afterFirst)?.id, 12)
  assert.equal(nextLearningStep(afterFirst)?.id, 13)
})

test('撤销前一步后进度和下一步回到实际状态', () => {
  const allDone = steps.map((step) => ({ ...step, done: true, completedAt: 'now' }))
  assert.equal(planProgressPercent(allDone), 100)
  assert.equal(currentLearningStep(allDone), null)
  assert.equal(nextLearningStep(allDone), null)

  const reopened = allDone.map((step, index) => ({ ...step, done: index === 0, completedAt: index === 0 ? 'now' : null }))
  assert.equal(planProgressPercent(reopened), 33)
  assert.equal(currentLearningStep(reopened)?.id, 12)
  assert.equal(nextLearningStep(reopened)?.id, 13)
})
