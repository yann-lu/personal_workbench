import test from 'node:test'
import assert from 'node:assert/strict'
import { isExplicitDraftConfirmation } from '../src/features/steward/confirm-intent.ts'

test('聊天输入中的明确确认意图被识别', () => {
  for (const text of ['确认', '确认吧', '好的，确认', '确认新增待办', '确认提交', '就这样', '可以，按这个来']) {
    assert.equal(isExplicitDraftConfirmation(text), true, text)
  }
})

test('修改、取消或带附加条件的“确认”不会被当作直接写入', () => {
  for (const text of [
    '确认一下标题对不对',
    '先别确认',
    '不确认',
    '确认，但是把日期改成明天',
    '取消',
    '算了，取消吧',
    '没问题的话就确认',
    '',
  ]) {
    assert.equal(isExplicitDraftConfirmation(text), false, text)
  }
})
