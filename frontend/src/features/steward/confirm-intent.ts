const LEADING_ACK = /^(?:好的|可以|行|嗯|没问题)/
const CONFIRM_WORDS = /^(?:确认|确定|提交|写入|保存)(?:提交|写入|新增|添加|创建)?(?:待办|问题)?(?:吧|了|呀)?$/
const SAME_PLAN = /^(?:就这样|就按这个(?:来|办)?|按这个(?:来|办))$/

export function isExplicitDraftConfirmation(text: string): boolean {
  const normalized = String(text || '').trim().replace(/[\s，,。.!！？?、：:]/g, '')
  if (!normalized) return false
  const body = normalized.replace(LEADING_ACK, '')
  return CONFIRM_WORDS.test(body) || SAME_PLAN.test(body)
}
