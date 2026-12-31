import type { LearningPlanStep } from '@/entities/workbench/api'

export function currentLearningStep(steps: LearningPlanStep[]): LearningPlanStep | null {
  return steps.find((step) => !step.done) ?? null
}

export function nextLearningStep(steps: LearningPlanStep[]): LearningPlanStep | null {
  const current = currentLearningStep(steps)
  if (!current) return null
  const index = steps.findIndex((step) => step === current)
  return steps.slice(index + 1).find((step) => !step.done) ?? null
}

export function planProgressPercent(steps: LearningPlanStep[]): number {
  if (!steps.length) return 0
  const completed = steps.filter((step) => step.done).length
  return Math.round((completed / steps.length) * 100)
}
