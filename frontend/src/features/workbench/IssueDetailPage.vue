<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import {
  ArrowLeft,
  ArrowRight,
  Bug,
  CheckCircle2,
  Clock3,
  FileText,
  GitBranch,
  Link2,
  ListChecks,
  Pencil,
  ShieldCheck,
  Sparkles,
  Wrench,
} from 'lucide-vue-next'
import {
  workbenchApi,
  type IssueDetail,
  type RequirementDetail,
  type TraceBotRecord,
} from '@/entities/workbench/api'
import { getDesktopBridge } from '@/shared/lib/desktop'
import { useRecentStore } from '@/stores/recent'
import { useWorkbenchMetaStore } from '@/stores/workbench-meta'
import Skeleton from '@/shared/ui/Skeleton.vue'

const route = useRoute()
const router = useRouter()
const bridge = getDesktopBridge()
const recentStore = useRecentStore()
const metaStore = useWorkbenchMetaStore()

const detail = ref<IssueDetail | null>(null)
const requirement = ref<RequirementDetail | null>(null)
const traceRecords = ref<TraceBotRecord[]>([])
const noteTitle = ref('')
const noteMissing = ref(false)
const loading = ref(true)
const loadError = ref('')

const issueId = computed(() => Number(route.params.id))

const sourceBack = computed(() => {
  const from = route.query.from
  if (typeof from !== 'string' || !from.startsWith('/') || from.startsWith('//')) return null
  if (from.startsWith('/requirements')) return { path: from, label: '返回需求' }
  if (from.startsWith('/p/')) return { path: from, label: '返回任务' }
  if (from.startsWith('/work')) return { path: from, label: '返回工作' }
  if (from.startsWith('/')) return { path: from, label: '返回来源' }
  return null
})

const statusMeta: Record<string, { label: string; tone: string }> = {
  investigating: { label: '排查中', tone: 'warm' },
  review: { label: '待跟进', tone: 'accent' },
  resolved: { label: '已解决', tone: 'neutral' },
}

const timelineKind: Record<string, string> = {
  created: '创建',
  note: '记录',
  occurrence: '再次发生',
  steps: '排查步骤',
  status: '状态变更',
  tracebot: 'TraceBot 人工回填',
}

const latestTrace = computed(() => traceRecords.value[0] || null)

function formatTime(value: string | null | undefined): string {
  if (!value) return '未填写'
  const date = new Date(value)
  if (Number.isNaN(date.getTime())) return value.replace('T', ' ').slice(0, 16)
  return new Intl.DateTimeFormat('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  }).format(date)
}

function statusOf(): { label: string; tone: string } {
  const status = detail.value?.issue.status || 'investigating'
  return statusMeta[status] || { label: status, tone: 'neutral' }
}

async function load(): Promise<void> {
  const id = issueId.value
  if (!Number.isFinite(id) || id <= 0) {
    loadError.value = '问题编号无效'
    loading.value = false
    return
  }
  loading.value = true
  loadError.value = ''
  requirement.value = null
  noteTitle.value = ''
  noteMissing.value = false
  try {
    const data = await workbenchApi.issue(id)
    detail.value = data
    metaStore.setIssueTitle(id, data.issue.title)
    recentStore.record({
      kind: 'issue',
      id: String(id),
      title: data.issue.title,
      subtitle: data.issue.systemName || '问题记录',
      path: `/issues/${id}`,
    })
    const jobs: Promise<unknown>[] = []
    jobs.push(
      workbenchApi
        .traceBotRecords(id)
        .then((records) => {
          traceRecords.value = records
        })
        .catch(() => {
          traceRecords.value = []
        }),
    )
    if (data.issue.taskId) {
      jobs.push(
        workbenchApi
          .requirementDetail(data.issue.taskId)
          .then((req) => {
            requirement.value = req
          })
          .catch(() => {
            requirement.value = null
          }),
      )
    }
    if (data.issue.localRef && bridge) {
      jobs.push(
        bridge
          .localRead(data.issue.localRef)
          .then((note) => {
            noteTitle.value = note.title
          })
          .catch(() => {
            noteMissing.value = true
          }),
      )
    }
    await Promise.allSettled(jobs)
  } catch {
    detail.value = null
    loadError.value = '问题详情加载失败，可能已删除或服务暂不可用'
  } finally {
    loading.value = false
  }
}

function goBack(): void {
  if (sourceBack.value) void router.push(sourceBack.value.path)
  else void router.push('/issues')
}

function openTrace(): void {
  void router.push(`/assistant?issue=${issueId.value}`)
}

function openEdit(): void {
  void router.push({ path: '/issues', query: { edit: String(issueId.value), from: 'detail' } })
}

function openRelatedTask(): void {
  const issue = detail.value?.issue
  if (!issue?.taskId || !issue.projectId) return
  const path = `/p/${issue.projectId}/task/${issue.taskId}?from=/issues/${issue.id}`
  recentStore.record({
    kind: 'task',
    id: String(issue.taskId),
    title: requirement.value?.title || '关联任务',
    subtitle: '任务',
    path,
  })
  void router.push(path)
}

function openRequirement(): void {
  if (!requirement.value) return
  void router.push(`/requirements/${requirement.value.taskId}?from=/issues/${issueId.value}`)
}

function openNote(): void {
  const ref = detail.value?.issue.localRef
  if (!ref || !bridge) return
  const path = `/local-library?note=${ref}&from=/issues/${issueId.value}`
  recentStore.record({
    kind: 'note',
    id: ref,
    title: noteTitle.value || detail.value?.issue.title || '关联笔记',
    subtitle: '本地笔记',
    path,
  })
  void router.push(path)
}

watch(issueId, () => {
  if (route.name === 'issue-detail') void load()
})

function onStewardChanged(): void {
  if (route.name === 'issue-detail') void load()
}

onMounted(() => {
  window.addEventListener('workbench:steward-changed', onStewardChanged)
  void load()
})

onBeforeUnmount(() => {
  window.removeEventListener('workbench:steward-changed', onStewardChanged)
})
</script>

<template>
  <div class="h-full overflow-y-auto">
    <div class="detail-page anim-view">
      <div class="detail-nav">
        <button class="back-link" @click="goBack">
          <ArrowLeft :size="15" />{{ sourceBack?.label || '返回问题列表' }}
        </button>
        <div v-if="detail" class="nav-actions">
          <button class="v2-btn" @click="openEdit"><Pencil :size="14" />编辑记录</button>
          <button v-if="detail.issue.status !== 'resolved'" class="v2-btn v2-btn-primary" @click="openTrace">
            <Sparkles :size="14" />在排查助手继续
          </button>
          <span v-else class="resolved-note"><CheckCircle2 :size="14" />已解决，可继续复盘</span>
        </div>
      </div>

      <div v-if="route.query.backfilled === '1' && detail" class="backfill-banner" role="status">
        <CheckCircle2 :size="16" />
        <span>TraceBot 结论已人工确认并回填，状态与时间线已持久更新。</span>
        <button @click="router.replace({ path: `/issues/${issueId}`, query: {} })">知道了</button>
      </div>

      <div v-if="loading" class="v2-reader space-y-4">
        <Skeleton width="36%" height="18px" />
        <Skeleton width="76%" height="34px" />
        <Skeleton width="60%" height="20px" />
        <Skeleton width="100%" height="120px" />
      </div>

      <section v-else-if="loadError" class="v2-reader error-state">
        <span class="reader-icon"><Bug :size="22" /></span>
        <h1>{{ loadError }}</h1>
        <p>记录未被替换或清除；可以重试，或返回问题列表。</p>
        <div class="flex flex-wrap gap-2">
          <button class="v2-btn v2-btn-primary" @click="load">重新加载</button>
          <button class="v2-btn" @click="router.push('/issues')">返回问题列表</button>
        </div>
      </section>

      <template v-else-if="detail">
        <article class="v2-reader">
          <header class="reader-head">
            <div class="reader-kicker">
              <span class="status-pill" :class="`tone-${statusOf().tone}`">{{ statusOf().label }}</span>
              <span class="readonly-tag"><ShieldCheck :size="12" />只读详情</span>
              <span class="issue-id">ISSUE #{{ detail.issue.id }}</span>
            </div>
            <h1>{{ detail.issue.title }}</h1>
            <p class="reader-lede">
              {{ detail.issue.symptom || '尚未填写现象描述。' }}
            </p>
            <div class="reader-actions">
              <button
                v-if="detail.issue.status !== 'resolved'"
                class="v2-btn v2-btn-primary"
                @click="openTrace"
              >
                <Sparkles :size="14" />在排查助手继续
              </button>
              <span v-if="detail.issue.status !== 'resolved'" class="action-hint">
                本机带入可编辑草稿，由你确认发送
              </span>
              <span class="inline-meta">最近更新 {{ formatTime(detail.issue.updatedAt) }}</span>
            </div>
          </header>

          <div class="focus-grid">
            <section class="next-step-box">
              <span class="micro-label">下一步</span>
              <p>
                <ArrowRight :size="17" />
                {{ detail.issue.reviewAction || detail.issue.rootCause || '补充排查下一步并记录结论' }}
              </p>
            </section>
            <dl class="keyfacts">
              <dt>系统</dt>
              <dd>{{ detail.issue.systemName || '未填写' }}</dd>
              <dt>环境</dt>
              <dd>{{ detail.issue.environment || '未填写' }}</dd>
              <dt>发生时间</dt>
              <dd>{{ formatTime(detail.issue.occurredAt) }}</dd>
              <dt>发生次数</dt>
              <dd>{{ detail.issue.occurrenceCount }} 次</dd>
              <dt>最近发生</dt>
              <dd>{{ formatTime(detail.issue.lastSeenAt) }}</dd>
            </dl>
          </div>

          <section class="detail-section">
            <div class="detail-section-head">
              <h2>根因与验证</h2>
              <span>结构化结论</span>
            </div>
            <div class="root-cause-grid">
              <div class="reason-card">
                <span class="micro-label">根因</span>
                <p>{{ detail.issue.rootCause || '尚未确认根因。排查后可在 TraceBot 回填或手动编辑。' }}</p>
              </div>
              <div class="reason-card">
                <span class="micro-label">验证 / 解决</span>
                <p>{{ detail.issue.resolution || '尚未填写验证结果或解决记录。' }}</p>
              </div>
              <div class="reason-card">
                <span class="micro-label">影响范围</span>
                <p>{{ detail.issue.impact || '未填写影响范围。' }}</p>
              </div>
              <div class="reason-card">
                <span class="micro-label">排查步骤</span>
                <p class="pre-line">{{ detail.issue.steps || '未填写排查步骤。' }}</p>
              </div>
            </div>
          </section>

          <section v-if="latestTrace" class="detail-section">
            <div class="detail-section-head">
              <h2>TraceBot 人工回填记录</h2>
              <span>{{ traceRecords.length }} 次已确认 · {{ formatTime(latestTrace.createdAt) }}</span>
            </div>
            <div class="trace-record">
              <div class="trace-record-head">
                <span class="plain-tag accent">人工确认</span>
                <span v-if="latestTrace.sessionRef" class="session-ref">
                  <Link2 :size="12" />{{ latestTrace.sessionRef }}
                </span>
              </div>
              <p class="pre-line">{{ latestTrace.conclusion }}</p>
              <p v-if="latestTrace.statusBefore !== latestTrace.statusAfter" class="trace-status-change">
                状态：{{ statusMeta[latestTrace.statusBefore || '']?.label || latestTrace.statusBefore }}
                <ArrowRight :size="12" />
                {{ statusMeta[latestTrace.statusAfter || '']?.label || latestTrace.statusAfter }}
              </p>
            </div>
          </section>

          <section class="detail-section">
            <div class="detail-section-head">
              <h2>排查时间线</h2>
              <span>{{ detail.timeline.length }} 条记录 · 追加不覆盖</span>
            </div>
            <ol v-if="detail.timeline.length" class="timeline">
              <li
                v-for="(entry, index) in detail.timeline"
                :key="entry.id"
                class="timeline-item"
                :class="{ current: index === detail.timeline.length - 1, confirmed: entry.kind === 'tracebot' }"
              >
                <div class="timeline-head">
                  <span class="timeline-time">{{ formatTime(entry.createdAt) }}</span>
                  <span class="timeline-kind">{{ timelineKind[entry.kind] || entry.kind }}</span>
                </div>
                <p class="timeline-text pre-line">{{ entry.content }}</p>
              </li>
            </ol>
            <p v-else class="empty-section">还没有时间线记录。</p>
          </section>

          <section class="detail-section">
            <div class="detail-section-head">
              <h2>相关记录</h2>
              <span>从两端打开并返回</span>
            </div>
            <div class="related-grid">
              <div v-if="requirement" class="related-card">
                <span class="related-icon"><ListChecks :size="16" /></span>
                <div class="min-w-0 flex-1">
                  <span class="micro-label">关联需求</span>
                  <button class="related-title" @click="openRequirement">{{ requirement.title }}</button>
                  <p>{{ requirement.projectName }} · {{ requirement.statusName || '状态未设' }}</p>
                  <p v-if="requirement.nextStep" class="related-next">下一步：{{ requirement.nextStep }}</p>
                </div>
                <div class="related-actions">
                  <button @click="openRequirement">打开需求 <ArrowRight :size="12" /></button>
                </div>
              </div>
              <div v-if="detail.issue.taskId && detail.issue.projectId" class="related-card">
                <span class="related-icon"><GitBranch :size="16" /></span>
                <div class="min-w-0 flex-1">
                  <span class="micro-label">关联任务</span>
                  <button class="related-title" @click="openRelatedTask">
                    {{ requirement?.title || `任务 #${detail.issue.taskId}` }}
                  </button>
                  <p>在项目任务详情中打开，返回后仍回到本问题。</p>
                </div>
                <div class="related-actions">
                  <button @click="openRelatedTask">打开任务 <ArrowRight :size="12" /></button>
                </div>
              </div>
              <div v-if="detail.issue.localRef" class="related-card">
                <span class="related-icon"><FileText :size="16" /></span>
                <div class="min-w-0 flex-1">
                  <span class="micro-label">关联本地笔记</span>
                  <p v-if="!bridge">仅 Mac 桌面端可打开，浏览器不读取本机文件。</p>
                  <p v-else-if="noteMissing">笔记未授权、已删除，或不在当前授权目录。</p>
                  <p v-else>{{ noteTitle || '已关联不透明笔记标识，打开时校验授权。' }}</p>
                </div>
                <div v-if="bridge && !noteMissing" class="related-actions">
                  <button @click="openNote">打开笔记 <ArrowRight :size="12" /></button>
                </div>
              </div>
              <div
                v-if="!requirement && !detail.issue.taskId && !detail.issue.localRef"
                class="related-empty"
              >
                尚未关联需求、任务或本地笔记；可通过“编辑记录”选择关联。
              </div>
            </div>
          </section>
        </article>
      </template>
    </div>
  </div>
</template>

<style scoped>
.detail-page {
  width: 100%;
  max-width: 980px;
  margin-inline: auto;
  padding: 24px clamp(16px, 3vw, 38px) 64px;
}
.detail-nav {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}
.back-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 3px 0;
  color: var(--text-muted);
  font-size: 12.5px;
}
.back-link:hover {
  color: var(--accent);
}
.nav-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}
.v2-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  min-height: 34px;
  padding: 0 12px;
  border: 1px solid var(--border);
  border-radius: 9px;
  background: var(--bg-surface);
  color: var(--text);
  font-size: 12.5px;
  font-weight: 600;
  white-space: nowrap;
}
.v2-btn:hover {
  border-color: var(--border-strong);
  color: var(--text-strong);
}
.v2-btn-primary {
  border-color: var(--accent);
  background: var(--accent);
  color: var(--accent-contrast);
}
.v2-btn-primary:hover {
  border-color: var(--accent-hover);
  background: var(--accent-hover);
  color: var(--accent-contrast);
}
.resolved-note {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: var(--text-muted);
  font-size: 12px;
}
.backfill-banner {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  padding: 10px 12px;
  border: 1px solid var(--accent-soft);
  border-radius: 10px;
  background: var(--accent-soft);
  color: var(--accent);
  font-size: 12px;
}
.backfill-banner button {
  margin-left: auto;
  font-weight: 600;
  white-space: nowrap;
}
.v2-reader {
  padding: 28px clamp(18px, 3.2vw, 34px) 30px;
  border: 1px solid var(--border);
  border-radius: 17px;
  background: var(--bg-surface);
  box-shadow: var(--shadow-soft);
}
.reader-kicker {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 7px;
}
.status-pill {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 23px;
  padding: 0 8px;
  border: 1px solid transparent;
  border-radius: 999px;
  font-size: 11px;
  font-weight: 650;
  line-height: 1;
  white-space: nowrap;
}
.status-pill::before {
  content: '';
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
}
.status-pill.tone-warm {
  border-color: var(--tag-orange-soft);
  background: var(--tag-orange-soft);
  color: var(--tag-orange-text);
}
.status-pill.tone-accent {
  border-color: var(--accent-soft);
  background: var(--accent-soft);
  color: var(--accent);
}
.status-pill.tone-neutral {
  border-color: var(--border);
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.readonly-tag,
.plain-tag {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  height: 22px;
  padding: 0 7px;
  border: 1px solid var(--border);
  border-radius: 6px;
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 600;
  letter-spacing: 0.02em;
  white-space: nowrap;
}
.plain-tag.accent {
  border-color: var(--accent-soft);
  background: var(--accent-soft);
  color: var(--accent);
}
.issue-id {
  color: var(--text-faint);
  font-family: var(--font-mono);
  font-size: 10.5px;
}
.reader-head h1 {
  margin-top: 10px;
  font-family: 'Iowan Old Style', 'Songti SC', 'STSong', 'Noto Serif CJK SC', serif;
  font-size: clamp(23px, 3vw, 30px);
  font-weight: 650;
  line-height: 1.27;
  letter-spacing: -0.015em;
  color: var(--text-strong);
}
.reader-lede {
  max-width: 72ch;
  margin-top: 10px;
  color: var(--text);
  font-size: 13.5px;
  line-height: 1.72;
  white-space: pre-wrap;
}
.reader-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  margin-top: 17px;
}
.action-hint,
.inline-meta {
  color: var(--text-faint);
  font-size: 11px;
}
.inline-meta {
  margin-left: auto;
}
.focus-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.25fr) minmax(190px, 0.75fr);
  gap: 22px;
  margin-top: 25px;
  padding-top: 20px;
  border-top: 1px solid var(--border);
}
.micro-label {
  display: block;
  color: var(--text-faint);
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: 0.09em;
}
.next-step-box p {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  max-width: 46ch;
  margin-top: 5px;
  color: var(--text-strong);
  font-size: 14.5px;
  font-weight: 600;
  line-height: 1.55;
}
.next-step-box svg {
  flex: none;
  margin-top: 3px;
  color: var(--accent);
}
.keyfacts {
  display: grid;
  grid-template-columns: auto minmax(0, 1fr);
  gap: 7px 14px;
  align-content: start;
  margin: 0;
  font-size: 12px;
}
.keyfacts dt {
  color: var(--text-faint);
  white-space: nowrap;
}
.keyfacts dd {
  margin: 0;
  color: var(--text);
}
.detail-section {
  margin-top: 26px;
  padding-top: 20px;
  border-top: 1px solid var(--border);
}
.detail-section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.detail-section-head h2 {
  color: var(--text-strong);
  font-size: 14px;
  font-weight: 650;
}
.detail-section-head span {
  color: var(--text-faint);
  font-size: 10.5px;
}
.root-cause-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.reason-card {
  min-width: 0;
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-subtle);
}
.reason-card p {
  margin-top: 4px;
  color: var(--text);
  font-size: 12.5px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}
.pre-line {
  white-space: pre-wrap;
}
.trace-record {
  padding: 13px 14px;
  border: 1px solid var(--border);
  border-radius: 11px;
  background: var(--bg-subtle);
}
.trace-record-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 7px;
}
.session-ref {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--text-muted);
  font-family: var(--font-mono);
  font-size: 10.5px;
  overflow-wrap: anywhere;
}
.trace-record p {
  color: var(--text);
  font-size: 12.5px;
  line-height: 1.7;
  overflow-wrap: anywhere;
}
.trace-status-change {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: 8px;
  color: var(--text-muted);
  font-size: 11px;
}
.timeline {
  position: relative;
  margin: 0 0 0 5px;
  padding: 0 0 0 22px;
  list-style: none;
}
.timeline::before {
  content: '';
  position: absolute;
  top: 7px;
  bottom: 7px;
  left: 0;
  width: 1px;
  background: var(--border);
}
.timeline-item {
  position: relative;
  padding-bottom: 17px;
}
.timeline-item:last-child {
  padding-bottom: 0;
}
.timeline-item::before {
  content: '';
  position: absolute;
  top: 5px;
  left: -26px;
  width: 9px;
  height: 9px;
  border: 2px solid var(--border-strong);
  border-radius: 50%;
  background: var(--bg-surface);
}
.timeline-item.current::before {
  border-color: var(--accent);
  background: var(--accent);
}
.timeline-item.confirmed::before {
  border-color: var(--tag-orange-solid);
  background: var(--tag-orange-solid);
}
.timeline-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 7px;
}
.timeline-time {
  color: var(--text-faint);
  font-family: var(--font-mono);
  font-size: 10.5px;
}
.timeline-kind {
  color: var(--text-muted);
  font-size: 10.5px;
  font-weight: 600;
}
.timeline-text {
  max-width: 74ch;
  margin-top: 3px;
  color: var(--text);
  font-size: 12.5px;
  line-height: 1.65;
  overflow-wrap: anywhere;
}
.empty-section {
  color: var(--text-muted);
  font-size: 12px;
}
.related-grid {
  display: grid;
  gap: 9px;
}
.related-card {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 12px 13px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: var(--bg-subtle);
}
.related-icon {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  flex: none;
  border-radius: 8px;
  background: var(--bg-surface);
  color: var(--text-muted);
}
.related-title {
  display: block;
  margin-top: 2px;
  color: var(--text-strong);
  font-size: 12.5px;
  font-weight: 650;
  text-align: left;
}
.related-title:hover {
  color: var(--accent);
}
.related-card p {
  margin-top: 2px;
  color: var(--text-muted);
  font-size: 11.5px;
  line-height: 1.5;
}
.related-next {
  color: var(--text) !important;
}
.related-actions {
  flex: none;
  margin-top: 2px;
}
.related-actions button {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  color: var(--accent);
  font-size: 11.5px;
  font-weight: 600;
  white-space: nowrap;
}
.related-actions button:hover {
  text-decoration: underline;
}
.related-empty {
  padding: 14px;
  border: 1px dashed var(--border-strong);
  border-radius: 10px;
  color: var(--text-muted);
  font-size: 12px;
}
.error-state {
  display: grid;
  justify-items: center;
  gap: 8px;
  padding-block: 54px;
  text-align: center;
}
.reader-icon {
  display: grid;
  place-items: center;
  width: 46px;
  height: 46px;
  border-radius: 12px;
  background: var(--bg-subtle);
  color: var(--text-muted);
}
.error-state h1 {
  font-size: 18px;
  font-weight: 650;
  color: var(--text-strong);
}
.error-state p {
  margin-bottom: 6px;
  color: var(--text-muted);
  font-size: 12.5px;
}
@media (max-width: 720px) {
  .focus-grid,
  .root-cause-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .inline-meta {
    margin-left: 0;
  }
  .related-card {
    flex-wrap: wrap;
  }
  .related-actions {
    margin-left: 40px;
  }
}
@media (max-width: 640px) {
  .detail-page {
    padding: 16px 12px 86px;
  }
  .v2-reader {
    padding: 20px 16px 24px;
  }
  .detail-section-head {
    align-items: flex-start;
    flex-direction: column;
    gap: 2px;
  }
}
</style>
