<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import axios from 'axios'
import {
  ArrowDown,
  ArrowLeft,
  ArrowRight,
  ArrowUp,
  BookOpen,
  Check,
  Circle,
  GraduationCap,
  LoaderCircle,
  PencilLine,
  Plus,
  RefreshCw,
  Sparkles,
  Trash2,
} from 'lucide-vue-next'
import {
  workbenchApi,
  type LearningPlan,
  type LearningPlanStatus,
  type LearningPlanStep,
  type LearningTrack,
} from '@/entities/workbench/api'
import { getDesktopBridge } from '@/shared/lib/desktop'
import { useToastStore } from '@/shared/ui/toast-store'
import {
  currentLearningStep,
  nextLearningStep,
  planProgressPercent,
} from './learning-plan'

interface DraftStep {
  id: number | null
  title: string
  action: string
  acceptance: string
  done: boolean
  completedAt: string | null
}

interface LearningPlanDraft {
  id?: number | null
  title: string
  goal: string
  summary: string
  base: string
  dailyMinutes: number | null
  model: string | null
  steps: DraftStep[]
}

const router = useRouter()
const toastStore = useToastStore()
const bridge = getDesktopBridge()

const goal = ref('')
const base = ref('')
const dailyMinutes = ref<number | null>(null)
const generating = ref(false)
const aiError = ref('')
const aiStatus = ref<LearningPlanStatus | null>(null)
const draft = ref<LearningPlanDraft | null>(null)
const saving = ref(false)
const draftError = ref('')

const plans = ref<LearningPlan[]>([])
const tracks = ref<LearningTrack[]>([])
const loading = ref(true)
const planError = ref('')
const selectedPlanId = ref<number | null>(null)
const busyStepId = ref<number | null>(null)
const focusRef = ref<HTMLElement | null>(null)

const selectedPlan = computed(() =>
  plans.value.find((plan) => plan.id === selectedPlanId.value) ?? null,
)
const selectedCurrentStep = computed(() =>
  selectedPlan.value ? currentLearningStep(selectedPlan.value.steps) : null,
)
const selectedNextStep = computed(() =>
  selectedPlan.value ? nextLearningStep(selectedPlan.value.steps) : null,
)
const selectedProgress = computed(() =>
  selectedPlan.value ? planProgressPercent(selectedPlan.value.steps) : 0,
)
const canSaveDraft = computed(() =>
  Boolean(
    draft.value &&
      draft.value.title.trim() &&
      draft.value.goal.trim() &&
      draft.value.steps.length &&
      draft.value.steps.every(
        (step) => step.title.trim() && step.action.trim() && step.acceptance.trim(),
      ),
  ),
)

function errorMessage(error: unknown, fallback: string): string {
  if (axios.isAxiosError(error)) {
    const body = error.response?.data as { message?: string } | undefined
    if (body?.message) return body.message
    return fallback
  }
  return error instanceof Error && error.message ? error.message : fallback
}

async function load(): Promise<void> {
  loading.value = true
  planError.value = ''
  try {
    plans.value = await workbenchApi.learningPlans()
  } catch (error) {
    planError.value = errorMessage(error, '学习计划加载失败，请稍后重试')
  }
  const [trackResult, statusResult] = await Promise.allSettled([
    workbenchApi.learningTracks(),
    workbenchApi.learningPlanStatus(),
  ])
  tracks.value = trackResult.status === 'fulfilled' ? trackResult.value : []
  aiStatus.value = statusResult.status === 'fulfilled' ? statusResult.value : null
  loading.value = false
}

async function generate(): Promise<void> {
  if (generating.value) return
  const target = goal.value.trim()
  if (!target) {
    aiError.value = '先写一句想学的目标'
    return
  }
  generating.value = true
  aiError.value = ''
  draftError.value = ''
  try {
    const result = await workbenchApi.generateLearningPlan({
      goal: target,
      base: base.value.trim() || undefined,
      dailyMinutes: dailyMinutes.value || null,
    })
    draft.value = {
      id: null,
      title: result.title,
      goal: result.goal,
      summary: result.summary || '',
      base: result.base || '',
      dailyMinutes: result.dailyMinutes,
      model: result.model,
      steps: result.steps.map((step) => ({
        id: null,
        title: step.title,
        action: step.action,
        acceptance: step.acceptance,
        done: false,
        completedAt: null,
      })),
    }
    selectedPlanId.value = null
  } catch (error) {
    aiError.value = errorMessage(
      error,
      '生成失败，输入已保留；请重试或直接手动建计划',
    )
  } finally {
    generating.value = false
  }
}

function startManual(): void {
  aiError.value = ''
  draftError.value = ''
  draft.value = {
    id: null,
    title: goal.value.trim().slice(0, 60) || '我的学习计划',
    goal: goal.value.trim(),
    summary: '',
    base: base.value.trim(),
    dailyMinutes: dailyMinutes.value,
    model: null,
    steps: [
      {
        id: null,
        title: '',
        action: '',
        acceptance: '',
        done: false,
        completedAt: null,
      },
    ],
  }
  selectedPlanId.value = null
}

function addStep(): void {
  if (!draft.value || draft.value.steps.length >= 8) return
  draft.value.steps.push({
    id: null,
    title: '',
    action: '',
    acceptance: '',
    done: false,
    completedAt: null,
  })
}

function removeStep(index: number): void {
  if (!draft.value || draft.value.steps.length <= 1) return
  draft.value.steps.splice(index, 1)
}

function moveStep(index: number, offset: number): void {
  if (!draft.value) return
  const target = index + offset
  if (target < 0 || target >= draft.value.steps.length) return
  const [step] = draft.value.steps.splice(index, 1)
  draft.value.steps.splice(target, 0, step)
}

async function saveDraft(): Promise<void> {
  const value = draft.value
  if (!value || saving.value) return
  draftError.value = ''
  if (!value.title.trim() || !value.goal.trim()) {
    draftError.value = '请填写计划标题和学习目标'
    return
  }
  const invalidIndex = value.steps.findIndex(
    (step) => !step.title.trim() || !step.action.trim() || !step.acceptance.trim(),
  )
  if (invalidIndex >= 0) {
    draftError.value = `第 ${invalidIndex + 1} 步还缺内容：请写清做什么和如何验收`
    return
  }
  saving.value = true
  try {
    const saved = await workbenchApi.saveLearningPlan({
      title: value.title.trim(),
      goal: value.goal.trim(),
      summary: value.summary.trim(),
      base: value.base.trim(),
      dailyMinutes: value.dailyMinutes,
      model: value.model,
      steps: value.steps.map((step) => ({
        title: step.title.trim(),
        action: step.action.trim(),
        acceptance: step.acceptance.trim(),
      })),
    })
    draft.value = null
    goal.value = ''
    base.value = ''
    dailyMinutes.value = null
    plans.value = await workbenchApi.learningPlans()
    if (saved.id) selectedPlanId.value = saved.id
    toastStore.success('学习计划已保存')
    await nextTick()
    focusRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  } catch (error) {
    draftError.value = errorMessage(error, '保存失败，预览内容已保留')
  } finally {
    saving.value = false
  }
}

async function openPlan(plan: LearningPlan): Promise<void> {
  if (!plan.id) return
  selectedPlanId.value = plan.id
  await nextTick()
  focusRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
}

function closePlan(): void {
  selectedPlanId.value = null
}

async function toggleStep(plan: LearningPlan, step: LearningPlanStep): Promise<void> {
  if (!plan.id || !step.id || busyStepId.value) return
  busyStepId.value = step.id
  try {
    const updated = step.done
      ? await workbenchApi.reopenLearningStep(plan.id, step.id)
      : await workbenchApi.completeLearningStep(plan.id, step.id)
    const index = plans.value.findIndex((item) => item.id === plan.id)
    if (index >= 0) plans.value[index] = updated
    toastStore.success(step.done ? `已撤销「${step.title}」` : `已完成「${step.title}」`)
  } catch (error) {
    toastStore.error(errorMessage(error, '进度保存失败，请稍后重试'))
  } finally {
    busyStepId.value = null
  }
}

async function deletePlan(plan: LearningPlan): Promise<void> {
  if (!plan.id || !window.confirm(`删除学习计划「${plan.title}」？已有进度也会移除。`)) return
  try {
    await workbenchApi.deleteLearningPlan(plan.id)
    if (selectedPlanId.value === plan.id) selectedPlanId.value = null
    plans.value = plans.value.filter((item) => item.id !== plan.id)
    toastStore.success('学习计划已删除')
  } catch (error) {
    toastStore.error(errorMessage(error, '删除失败，请稍后重试'))
  }
}

function continueTrack(track: LearningTrack): void {
  const step = track.steps.find((item) => !item.done)
  if (step) {
    void router.push(`/p/${track.projectId}/task/${step.id}?from=/learning`)
  } else {
    void router.push(`/p/${track.projectId}/task/${track.taskId}?from=/learning`)
  }
}

function openTrackNote(track: LearningTrack): void {
  if (!track.localRef) return
  void router.push({ path: '/local-library', query: { note: track.localRef, from: '/learning' } })
}

function stepNumber(plan: LearningPlan, step: LearningPlanStep): number {
  return plan.steps.findIndex((item) => item.id === step.id) + 1
}

function displayDate(value: string | null): string {
  return value ? value.replace('T', ' ').slice(0, 10) : ''
}

onMounted(load)
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="learning-page anim-view">
      <header class="learning-head">
        <div>
          <p class="eyebrow"><GraduationCap :size="14" />LEARNING</p>
          <h1>学习</h1>
          <p class="sub">说一句想学的，生成可执行、可验收的小步骤。</p>
        </div>
      </header>

      <section class="goal-card" aria-label="AI 生成学习计划">
        <form class="goal-form" @submit.prevent="generate">
          <label class="goal-label" for="learning-goal">一句话学习目标</label>
          <textarea
            id="learning-goal"
            v-model="goal"
            rows="2"
            maxlength="1000"
            placeholder="例如：我是 Java 后端，想每天用 20 分钟学习 Agent 评测"
          />
          <div class="goal-options">
            <label class="optional-field">
              <span>当前基础（可选）</span>
              <input
                v-model="base"
                type="text"
                maxlength="300"
                placeholder="例如：Java 后端，没做过评测"
              />
            </label>
            <label class="optional-field minutes-field">
              <span>每天分钟（可选）</span>
              <input
                v-model.number="dailyMinutes"
                type="number"
                min="5"
                max="240"
                inputmode="numeric"
                placeholder="20"
              />
            </label>
            <div class="goal-actions">
              <button
                type="button"
                class="btn btn-quiet"
                :disabled="generating"
                @click="startManual"
              >
                <PencilLine :size="14" />手动创建
              </button>
              <button
                type="submit"
                class="btn btn-primary"
                :disabled="generating || !goal.trim()"
              >
                <LoaderCircle v-if="generating" :size="15" class="spin" />
                <Sparkles v-else :size="15" />
                {{ generating ? '正在生成…' : draft ? '重新生成' : '生成计划' }}
              </button>
            </div>
          </div>
        </form>
        <p v-if="aiStatus && !aiStatus.configured" class="inline-hint">
          本机学习模型尚未配置，仍可直接手动建计划。
        </p>
        <p v-if="aiError" class="inline-alert" role="alert">
          <span>{{ aiError }}</span>
          <button type="button" @click="startManual">直接手动建计划</button>
        </p>
      </section>

      <section v-if="draft" class="preview-card" aria-label="学习计划预览">
        <div class="preview-head">
          <div>
            <span class="section-kicker">确认前可任意修改</span>
            <h2>学习计划预览</h2>
          </div>
          <span class="source-pill">
            {{ draft.model ? `AI · ${draft.model}` : '手动创建' }}
          </span>
        </div>

        <label class="preview-field title-field">
          <span>计划标题</span>
          <input v-model="draft.title" type="text" maxlength="120" />
        </label>
        <label class="preview-field">
          <span>学习目标</span>
          <textarea v-model="draft.goal" rows="2" maxlength="1000" />
        </label>
        <label class="preview-field">
          <span>一句话说明</span>
          <input v-model="draft.summary" type="text" maxlength="500" />
        </label>

        <div class="step-editor-head">
          <h3>步骤</h3>
          <span>每步写清“做什么”和“如何验收”</span>
        </div>
        <ol class="step-editor">
          <li v-for="(step, index) in draft.steps" :key="index" class="step-editor-row">
            <span class="step-index">{{ index + 1 }}</span>
            <div class="step-editor-fields">
              <input
                v-model="step.title"
                type="text"
                maxlength="120"
                :aria-label="`第 ${index + 1} 步标题`"
                placeholder="步骤标题"
              />
              <label>
                <span>做什么</span>
                <textarea
                  v-model="step.action"
                  rows="2"
                  maxlength="1000"
                  :aria-label="`第 ${index + 1} 步做什么`"
                  placeholder="这一小步具体做什么"
                />
              </label>
              <label>
                <span>如何验收</span>
                <textarea
                  v-model="step.acceptance"
                  rows="2"
                  maxlength="600"
                  :aria-label="`第 ${index + 1} 步如何验收`"
                  placeholder="完成后能观察到什么结果"
                />
              </label>
            </div>
            <div class="step-tools">
              <button
                type="button"
                :disabled="index === 0"
                title="上移"
                :aria-label="`上移第 ${index + 1} 步`"
                @click="moveStep(index, -1)"
              >
                <ArrowUp :size="14" />
              </button>
              <button
                type="button"
                :disabled="index === draft.steps.length - 1"
                title="下移"
                :aria-label="`下移第 ${index + 1} 步`"
                @click="moveStep(index, 1)"
              >
                <ArrowDown :size="14" />
              </button>
              <button
                type="button"
                :disabled="draft.steps.length <= 1"
                title="移除步骤"
                :aria-label="`移除第 ${index + 1} 步`"
                @click="removeStep(index)"
              >
                <Trash2 :size="14" />
              </button>
            </div>
          </li>
        </ol>

        <button
          type="button"
          class="add-step"
          :disabled="draft.steps.length >= 8"
          @click="addStep"
        >
          <Plus :size="14" />再添一步
        </button>
        <p v-if="draftError" class="inline-alert" role="alert">{{ draftError }}</p>

        <div class="preview-actions">
          <button type="button" class="btn" :disabled="generating" @click="generate">
            <RefreshCw :size="14" />重新生成
          </button>
          <button
            type="button"
            class="btn btn-primary"
            :disabled="saving || !canSaveDraft"
            @click="saveDraft"
          >
            {{ saving ? '保存中…' : '确认保存' }}
          </button>
        </div>
      </section>

      <section v-if="selectedPlan" ref="focusRef" class="plan-focus">
        <div class="focus-top">
          <button type="button" class="back-link" @click="closePlan">
            <ArrowLeft :size="14" />全部计划
          </button>
          <button
            type="button"
            class="delete-link"
            aria-label="删除学习计划"
            @click="deletePlan(selectedPlan)"
          >
            <Trash2 :size="14" />
          </button>
        </div>
        <header class="focus-head">
          <div>
            <span class="section-kicker">学习计划</span>
            <h2>{{ selectedPlan.title }}</h2>
            <p>{{ selectedPlan.summary || selectedPlan.goal }}</p>
          </div>
          <span class="progress-number">{{ selectedPlan.completedSteps }} / {{ selectedPlan.totalSteps }}</span>
        </header>
        <div
          class="focus-progress"
          role="progressbar"
          :aria-valuenow="selectedProgress"
          aria-valuemin="0"
          aria-valuemax="100"
        >
          <span :style="{ width: `${selectedProgress}%` }" />
        </div>

        <article v-if="selectedCurrentStep" class="current-step-card">
          <span class="step-badge">当前一步 · {{ stepNumber(selectedPlan, selectedCurrentStep) }}</span>
          <h3>{{ selectedCurrentStep.title }}</h3>
          <div class="focus-detail">
            <strong>做什么</strong>
            <p>{{ selectedCurrentStep.action }}</p>
          </div>
          <div class="focus-detail acceptance">
            <strong>如何验收</strong>
            <p>{{ selectedCurrentStep.acceptance }}</p>
          </div>
          <button
            type="button"
            class="btn btn-primary"
            :disabled="busyStepId === selectedCurrentStep.id"
            @click="toggleStep(selectedPlan, selectedCurrentStep)"
          >
            <Check :size="15" />完成这一步
          </button>
        </article>

        <article v-if="selectedNextStep" class="next-step-card">
          <span class="next-label">下一步</span>
          <h4>{{ selectedNextStep.title }}</h4>
          <p>{{ selectedNextStep.action }}</p>
        </article>

        <article v-else-if="!selectedCurrentStep" class="finished-card">
          <span class="finished-icon"><Check :size="18" /></span>
          <h3>这一轮学习已完成</h3>
          <p>所有步骤都按你的确认完成。可以在下面撤销任意一步，继续复习。</p>
        </article>

        <ol class="saved-steps">
          <li
            v-for="step in selectedPlan.steps"
            :key="step.id ?? step.title"
            class="saved-step"
            :class="{
              done: step.done,
              current: selectedCurrentStep?.id === step.id,
            }"
          >
            <button
              type="button"
              class="saved-check"
              :disabled="busyStepId === step.id"
              :aria-label="step.done ? `撤销「${step.title}」` : `完成「${step.title}」`"
              @click="toggleStep(selectedPlan, step)"
            >
              <Check v-if="step.done" :size="12" :stroke-width="2.6" />
              <Circle v-else :size="11" />
            </button>
            <div class="saved-step-copy">
              <strong>{{ step.title }}</strong>
              <span v-if="step.done">已完成</span>
              <span v-else-if="selectedCurrentStep?.id === step.id">当前一步</span>
              <span v-else>待学习</span>
            </div>
            <span class="saved-state">{{ step.done ? '已完成' : '待学习' }}</span>
          </li>
        </ol>
      </section>

      <section v-else class="plans-section">
        <div class="section-head">
          <div>
            <span class="section-kicker">我的计划</span>
            <h2>继续学习</h2>
          </div>
          <span v-if="plans.length" class="plan-count">{{ plans.length }} 个计划</span>
        </div>

        <p v-if="planError" class="inline-alert" role="alert">
          {{ planError }}<button type="button" @click="load">重试</button>
        </p>
        <div v-else-if="loading" class="plan-grid" aria-hidden="true">
          <div v-for="i in 2" :key="i" class="plan-card skeleton-card" />
        </div>
        <div v-else-if="plans.length" class="plan-grid">
          <article v-for="plan in plans" :key="plan.id ?? plan.goal" class="plan-card">
            <button type="button" class="plan-card-main" @click="openPlan(plan)">
              <span class="plan-model">{{ plan.model ? `AI · ${plan.model}` : '手动创建' }}</span>
              <h3>{{ plan.title }}</h3>
              <p class="plan-goal">{{ plan.goal }}</p>
              <div class="card-progress">
                <span>{{ plan.completedSteps }} / {{ plan.totalSteps }} 步</span>
                <strong>{{ planProgressPercent(plan.steps) }}%</strong>
              </div>
              <div class="card-progress-bar">
                <span :style="{ width: `${planProgressPercent(plan.steps)}%` }" />
              </div>
              <div v-if="currentLearningStep(plan.steps)" class="card-next">
                <span>当前一步</span>
                <strong>{{ currentLearningStep(plan.steps)?.title }}</strong>
              </div>
              <div v-if="nextLearningStep(plan.steps)" class="card-next muted">
                <span>下一步</span>
                <strong>{{ nextLearningStep(plan.steps)?.title }}</strong>
              </div>
            </button>
            <div class="card-foot">
              <span>更新于 {{ displayDate(plan.updatedAt) }}</span>
              <button type="button" class="continue-link" @click="openPlan(plan)">
                {{ currentLearningStep(plan.steps) ? '继续学习' : '查看计划' }}
                <ArrowRight :size="14" />
              </button>
            </div>
          </article>
        </div>
        <div v-else class="empty-plans">
          <span class="empty-icon"><BookOpen :size="19" /></span>
          <div>
            <h3>还没有学习计划</h3>
            <p>在上方写一句目标，生成预览并确认后才会保存。</p>
          </div>
        </div>
      </section>

      <details v-if="tracks.length" class="legacy-tracks">
        <summary>
          <span>旧版任务关联进度</span>
          <span>{{ tracks.length }} 项 · 已保留</span>
        </summary>
        <div class="legacy-list">
          <article v-for="track in tracks" :key="track.id" class="legacy-card">
            <div>
              <span class="legacy-project">{{ track.projectName }}</span>
              <h3>{{ track.name }}</h3>
              <p v-if="track.summary">{{ track.summary }}</p>
              <p class="legacy-progress">
                {{ track.completedSteps }} / {{ track.totalSteps }} 步
                <span v-if="track.derivedNextStep">· {{ track.derivedNextStep }}</span>
              </p>
            </div>
            <div class="legacy-actions">
              <button v-if="track.localRef && bridge" type="button" @click="openTrackNote(track)">
                打开笔记
              </button>
              <button type="button" class="btn" @click="continueTrack(track)">
                继续旧进度<ArrowRight :size="13" />
              </button>
            </div>
          </article>
        </div>
      </details>
    </div>
  </div>
</template>

<style scoped>
.learning-page {
  width: 100%;
  max-width: 1040px;
  margin-inline: auto;
  padding: 28px clamp(16px, 3vw, 40px) 76px;
}
.learning-head {
  margin-bottom: 18px;
}
.eyebrow {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--accent);
  font-size: 10.5px;
  font-weight: 750;
  letter-spacing: 0.12em;
}
.learning-head h1 {
  margin-top: 4px;
  color: var(--text-strong);
  font-family: 'Iowan Old Style', 'Songti SC', 'STSong', 'Noto Serif CJK SC', serif;
  font-size: clamp(28px, 4vw, 38px);
  font-weight: 650;
  line-height: 1.15;
}
.sub {
  margin-top: 6px;
  color: var(--text-muted);
  font-size: 13px;
  line-height: 1.6;
}
.goal-card,
.preview-card,
.plan-focus,
.plans-section,
.legacy-tracks {
  border: 1px solid var(--border);
  border-radius: 16px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
}
.goal-card {
  padding: 18px 20px;
  border-color: color-mix(in srgb, var(--accent) 35%, var(--border));
}
.goal-form {
  display: grid;
  gap: 10px;
}
.goal-label {
  color: var(--text-strong);
  font-size: 12.5px;
  font-weight: 700;
}
.goal-form > textarea {
  min-height: 74px;
  padding: 12px 13px;
  resize: vertical;
  border: 1px solid var(--control-border);
  border-radius: 11px;
  background: var(--bg-app);
  color: var(--text-strong);
  font-size: 14px;
  line-height: 1.6;
  outline: none;
  transition: border-color 140ms ease, box-shadow 140ms ease;
}
.goal-form > textarea:focus,
.goal-options input:focus,
.preview-field input:focus,
.preview-field textarea:focus,
.step-editor-fields input:focus,
.step-editor-fields textarea:focus {
  border-color: var(--accent);
  box-shadow: 0 0 0 3px var(--accent-soft);
}
.goal-form > textarea::placeholder,
.goal-options input::placeholder,
.preview-field input::placeholder,
.preview-field textarea::placeholder,
.step-editor-fields input::placeholder,
.step-editor-fields textarea::placeholder {
  color: var(--text-faint);
}
.goal-options {
  display: grid;
  grid-template-columns: minmax(160px, 1fr) 132px auto;
  gap: 9px;
  align-items: end;
}
.optional-field,
.preview-field,
.step-editor-fields label {
  display: grid;
  gap: 5px;
  color: var(--text-muted);
  font-size: 11.5px;
}
.optional-field input,
.preview-field input,
.preview-field textarea,
.step-editor-fields input,
.step-editor-fields textarea {
  width: 100%;
  padding: 8px 10px;
  border: 1px solid var(--control-border);
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text-strong);
  font-size: 12.5px;
  line-height: 1.5;
  outline: none;
}
.preview-field textarea,
.step-editor-fields textarea {
  resize: vertical;
}
.goal-actions {
  display: flex;
  gap: 7px;
  justify-content: flex-end;
}
.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 36px;
  padding: 0 12px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--bg-surface);
  color: var(--text);
  font-size: 12.5px;
  font-weight: 650;
  white-space: nowrap;
  transition: border-color 120ms ease, background-color 120ms ease, color 120ms ease;
}
.btn:hover:not(:disabled) {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
.btn-primary {
  border-color: var(--accent);
  background: var(--accent);
  color: var(--accent-contrast);
}
.btn-primary:hover:not(:disabled) {
  border-color: var(--accent-hover);
  background: var(--accent-hover);
  color: var(--accent-contrast);
}
.btn-quiet {
  border-color: transparent;
  background: transparent;
  color: var(--text-muted);
}
.btn:disabled {
  cursor: not-allowed;
  opacity: 0.55;
}
.inline-hint {
  margin-top: 10px;
  color: var(--text-muted);
  font-size: 11.5px;
}
.inline-alert {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  padding: 9px 11px;
  border-radius: 9px;
  background: var(--tag-red-soft);
  color: var(--tag-red-text);
  font-size: 12px;
  line-height: 1.5;
}
.inline-alert button {
  color: inherit;
  font-weight: 700;
  text-decoration: underline;
  text-underline-offset: 2px;
}
.preview-card {
  margin-top: 16px;
  padding: 20px;
}
.preview-head,
.section-head,
.focus-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}
.preview-head h2,
.section-head h2 {
  margin-top: 2px;
  color: var(--text-strong);
  font-size: 18px;
  font-weight: 700;
}
.section-kicker {
  color: var(--text-faint);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.08em;
}
.source-pill,
.plan-count {
  flex: none;
  padding: 4px 8px;
  border-radius: 999px;
  background: var(--bg-subtle);
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 600;
}
.preview-field {
  margin-top: 13px;
}
.title-field input {
  font-size: 16px;
  font-weight: 700;
}
.step-editor-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--border);
}
.step-editor-head h3 {
  color: var(--text-strong);
  font-size: 13.5px;
  font-weight: 700;
}
.step-editor-head span {
  color: var(--text-faint);
  font-size: 11px;
}
.step-editor {
  display: grid;
  gap: 10px;
  margin-top: 9px;
}
.step-editor-row {
  display: grid;
  grid-template-columns: 28px minmax(0, 1fr) 30px;
  gap: 9px;
  padding: 12px;
  border: 1px solid var(--border);
  border-radius: 11px;
  background: var(--bg-app);
}
.step-index {
  display: grid;
  width: 26px;
  height: 26px;
  place-items: center;
  border-radius: 8px;
  background: var(--accent-soft);
  color: var(--accent);
  font-size: 11px;
  font-weight: 750;
}
.step-editor-fields {
  display: grid;
  gap: 7px;
}
.step-editor-fields input {
  font-weight: 650;
}
.step-tools {
  display: grid;
  align-content: start;
  gap: 2px;
}
.step-tools button {
  display: grid;
  width: 28px;
  height: 28px;
  place-items: center;
  border-radius: 7px;
  color: var(--text-muted);
}
.step-tools button:hover:not(:disabled) {
  background: var(--bg-subtle);
  color: var(--text-strong);
}
.step-tools button:disabled {
  opacity: 0.28;
}
.add-step {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  margin-top: 9px;
  padding: 6px 3px;
  color: var(--accent);
  font-size: 12px;
  font-weight: 650;
}
.preview-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 15px;
  padding-top: 14px;
  border-top: 1px solid var(--border);
}
.plans-section {
  margin-top: 22px;
  padding: 20px;
}
.plan-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-top: 14px;
}
.plan-card {
  min-width: 0;
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: 13px;
  background: var(--bg-app);
}
.plan-card-main {
  width: 100%;
  text-align: left;
}
.plan-model {
  color: var(--text-faint);
  font-size: 10px;
  font-weight: 650;
}
.plan-card h3 {
  margin-top: 3px;
  color: var(--text-strong);
  font-size: 15px;
  font-weight: 700;
  line-height: 1.4;
}
.plan-goal {
  display: -webkit-box;
  margin-top: 4px;
  overflow: hidden;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.55;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
}
.card-progress {
  display: flex;
  justify-content: space-between;
  margin-top: 12px;
  color: var(--text-muted);
  font-size: 11px;
}
.card-progress strong {
  color: var(--accent);
  font-weight: 700;
}
.card-progress-bar,
.focus-progress {
  height: 5px;
  overflow: hidden;
  border-radius: 999px;
  background: var(--bg-subtle);
}
.card-progress-bar {
  margin-top: 5px;
}
.card-progress-bar span,
.focus-progress span {
  display: block;
  height: 100%;
  border-radius: inherit;
  background: var(--accent);
  transition: width 220ms ease;
}
.card-next {
  display: grid;
  gap: 2px;
  margin-top: 11px;
  padding-top: 10px;
  border-top: 1px solid var(--border);
}
.card-next span {
  color: var(--accent);
  font-size: 10px;
  font-weight: 700;
}
.card-next strong {
  overflow: hidden;
  color: var(--text);
  font-size: 12px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.card-next.muted span {
  color: var(--text-faint);
}
.card-next.muted strong {
  color: var(--text-muted);
}
.card-foot {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 13px;
  padding-top: 10px;
  border-top: 1px solid var(--border);
  color: var(--text-faint);
  font-size: 10.5px;
}
.continue-link,
.back-link,
.delete-link {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--accent);
  font-size: 12px;
  font-weight: 650;
}
.skeleton-card {
  min-height: 190px;
  background: linear-gradient(90deg, var(--bg-app), var(--bg-subtle), var(--bg-app));
  background-size: 200% 100%;
  animation: shimmer 1.4s linear infinite;
}
@keyframes shimmer {
  to {
    background-position: -200% 0;
  }
}
.empty-plans {
  display: flex;
  align-items: center;
  gap: 11px;
  margin-top: 15px;
  padding: 18px 3px 3px;
}
.empty-icon {
  display: grid;
  width: 38px;
  height: 38px;
  flex: none;
  place-items: center;
  border-radius: 11px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.empty-plans h3 {
  color: var(--text-strong);
  font-size: 13.5px;
  font-weight: 700;
}
.empty-plans p {
  margin-top: 2px;
  color: var(--text-muted);
  font-size: 11.5px;
}
.plan-focus {
  margin-top: 22px;
  padding: 21px;
}
.focus-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
.delete-link {
  color: var(--text-faint);
}
.delete-link:hover {
  color: var(--tag-red-text);
}
.focus-head {
  align-items: flex-end;
  margin-top: 13px;
}
.focus-head h2 {
  margin-top: 3px;
  color: var(--text-strong);
  font-size: clamp(21px, 3vw, 27px);
  font-weight: 700;
  line-height: 1.25;
}
.focus-head p {
  margin-top: 5px;
  color: var(--text-muted);
  font-size: 12px;
  line-height: 1.55;
}
.progress-number {
  color: var(--accent);
  font-size: 14px;
  font-weight: 750;
  white-space: nowrap;
}
.focus-progress {
  margin-top: 13px;
}
.current-step-card {
  margin-top: 17px;
  padding: 18px;
  border: 1px solid color-mix(in srgb, var(--accent) 34%, var(--border));
  border-radius: 13px;
  background: color-mix(in srgb, var(--bg-app) 82%, var(--accent-soft));
}
.step-badge,
.next-label {
  color: var(--accent);
  font-size: 10.5px;
  font-weight: 750;
  letter-spacing: 0.04em;
}
.current-step-card h3 {
  margin-top: 5px;
  color: var(--text-strong);
  font-size: 19px;
  font-weight: 700;
  line-height: 1.35;
}
.focus-detail {
  margin-top: 14px;
}
.focus-detail strong {
  display: block;
  color: var(--text-strong);
  font-size: 11.5px;
  font-weight: 700;
}
.focus-detail p {
  margin-top: 3px;
  color: var(--text);
  font-size: 13px;
  line-height: 1.65;
}
.focus-detail.acceptance {
  margin-top: 11px;
  padding: 10px 11px;
  border-radius: 9px;
  background: var(--bg-surface);
}
.current-step-card .btn {
  margin-top: 15px;
}
.next-step-card {
  margin-top: 12px;
  padding: 13px 15px;
  border: 1px dashed var(--border-strong);
  border-radius: 11px;
}
.next-label {
  color: var(--text-muted);
}
.next-step-card h4 {
  margin-top: 3px;
  color: var(--text-strong);
  font-size: 13.5px;
  font-weight: 700;
}
.next-step-card p {
  margin-top: 3px;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.55;
}
.finished-card {
  display: grid;
  justify-items: start;
  gap: 5px;
  margin-top: 16px;
  padding: 17px;
  border-radius: 12px;
  background: var(--tag-green-soft);
  color: var(--tag-green-text);
}
.finished-icon {
  display: grid;
  width: 32px;
  height: 32px;
  place-items: center;
  border-radius: 9px;
  background: color-mix(in srgb, var(--tag-green-text) 14%, transparent);
}
.finished-card h3 {
  font-size: 15px;
  font-weight: 700;
}
.finished-card p {
  font-size: 11.5px;
  line-height: 1.55;
}
.saved-steps {
  display: grid;
  gap: 5px;
  margin-top: 18px;
  padding-top: 14px;
  border-top: 1px solid var(--border);
}
.saved-step {
  display: flex;
  align-items: center;
  gap: 9px;
  min-height: 38px;
  padding: 4px 6px;
  border-radius: 8px;
}
.saved-step.current {
  background: var(--accent-soft);
}
.saved-check {
  display: grid;
  width: 20px;
  height: 20px;
  flex: none;
  place-items: center;
  border: 1.4px solid var(--border-strong);
  border-radius: 50%;
  color: var(--text-faint);
}
.saved-step.done .saved-check {
  border-color: var(--accent);
  background: var(--accent);
  color: var(--accent-contrast);
}
.saved-step-copy {
  display: flex;
  min-width: 0;
  flex: 1;
  align-items: baseline;
  gap: 7px;
}
.saved-step-copy strong {
  min-width: 0;
  overflow: hidden;
  color: var(--text);
  font-size: 12.5px;
  font-weight: 600;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.saved-step.done .saved-step-copy strong {
  color: var(--text-muted);
  text-decoration: line-through;
}
.saved-step-copy span {
  flex: none;
  color: var(--accent);
  font-size: 10px;
  font-weight: 650;
}
.saved-state {
  flex: none;
  color: var(--text-faint);
  font-size: 10px;
}
.legacy-tracks {
  margin-top: 18px;
  padding: 0 18px;
}
.legacy-tracks summary {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 0;
  cursor: pointer;
  color: var(--text);
  font-size: 12px;
  font-weight: 650;
  list-style: none;
}
.legacy-tracks summary::-webkit-details-marker {
  display: none;
}
.legacy-tracks summary span:last-child {
  color: var(--text-faint);
  font-size: 10.5px;
  font-weight: 500;
}
.legacy-list {
  display: grid;
  gap: 8px;
  padding: 0 0 15px;
}
.legacy-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 11px 12px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-app);
}
.legacy-project {
  color: var(--text-faint);
  font-size: 10px;
}
.legacy-card h3 {
  margin-top: 2px;
  color: var(--text-strong);
  font-size: 12.5px;
  font-weight: 700;
}
.legacy-card p {
  margin-top: 3px;
  color: var(--text-muted);
  font-size: 11px;
  line-height: 1.5;
}
.legacy-actions {
  display: flex;
  flex: none;
  gap: 7px;
}
.legacy-actions > button:not(.btn) {
  color: var(--accent);
  font-size: 11.5px;
  font-weight: 600;
}
.spin {
  animation: spin 800ms linear infinite;
}
@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
button:focus-visible,
summary:focus-visible,
input:focus-visible,
textarea:focus-visible {
  outline: 2px solid var(--accent);
  outline-offset: 2px;
}
@media (max-width: 760px) {
  .learning-page {
    padding: 22px 14px 90px;
  }
  .goal-options {
    grid-template-columns: minmax(0, 1fr) 122px;
  }
  .goal-actions {
    grid-column: 1 / -1;
  }
  .plan-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .legacy-card {
    align-items: flex-start;
    flex-direction: column;
  }
}
@media (max-width: 520px) {
  .goal-card,
  .preview-card,
  .plan-focus,
  .plans-section {
    padding: 15px;
  }
  .goal-options {
    grid-template-columns: minmax(0, 1fr);
  }
  .goal-actions {
    justify-content: stretch;
  }
  .goal-actions .btn {
    flex: 1;
  }
  .step-editor-row {
    grid-template-columns: 26px minmax(0, 1fr);
  }
  .step-tools {
    grid-column: 2;
    display: flex;
  }
  .focus-head {
    align-items: flex-start;
    flex-direction: column;
    gap: 8px;
  }
  .preview-actions {
    flex-direction: column-reverse;
  }
  .preview-actions .btn {
    width: 100%;
  }
  .saved-step-copy span {
    display: none;
  }
}
</style>
