<script setup lang="ts">
import { ref, computed, reactive, watch } from 'vue'
import {
  Box,
  UserRound,
  Clock,
  X,
  ArrowRight,
  CheckCircle2,
  Check,
  Flag,
  Search,
  ShieldAlert,
  Wrench,
  Bell,
  MessageSquare,
} from 'lucide-vue-next'
import { useSession, useTask, api, tell, ApiError } from './api'
import {
  levels,
  actions,
  states,
  lifecycle,
  date,
  zone,
  type Assessment,
  type Detail,
  type Entry,
  type Page,
  type State,
} from './domain'
import UiSelect from './UiSelect.vue'
import StatusBadge from './StatusBadge.vue'
import Advice from './Advice.vue'
import AiDiscussionPanel from './AiDiscussionPanel.vue'
import Pager from './Pager.vue'
import { renderMarkdown } from './markdown'

const props = defineProps<{ id: number; refreshToken?: number }>(),
  emit = defineEmits<{ updated: [] }>()

const session = useSession(),
  { busy, run } = useTask()

const url = computed(() => '/incidents/' + props.id)
const detail = ref<Detail>(),
  timeline = ref<Page<Entry>>(),
  latestRepair = ref<Entry>(),
  triageOptions = ref<Assessment[]>([]),
  tab = ref('概览'),
  detailLoading = ref(false),
  timelineLoading = ref(false),
  detailError = ref(''),
  modalError = ref('')

const levelOptions = levels.map((value) => ({ label: value, value }))
const actionOptions = Object.entries(actions).map(([value, label]) => ({ value, label }))
const verifyOptions = [
  { label: '验证通过', value: true },
  { label: '打回处置', value: false },
]
const baseTabs = ['概览', '评估历史', '处置时间轴'] as const
const discussTab = 'AI 研判讨论'
const tabs = computed(() =>
  session.role && session.role !== 'REPORTER' ? [...baseTabs, discussTab] : [...baseTabs],
)
const canDiscuss = computed(() => {
  const s = detail.value?.status
  return (
    session.role !== 'REPORTER' &&
    Boolean(s && ['PENDING_TRIAGE', 'TRIAGED', 'IN_PROGRESS', 'PENDING_VERIFY'].includes(s))
  )
})
const names = {
  update: '补充描述',
  cancel: '撤回工单',
  reject: '驳回',
  triage: '认领并定级',
  start: '开始处置',
  actions: '追加处置记录',
  'submit-verify': '提请验证',
  verify: '验证结果',
  close: '复盘归档',
  'ai-assess': '重新评估',
}
type Op = keyof typeof names
const op = ref<Op>()
const form = reactive({
  text: '',
  level: '',
  assessmentId: 0,
  method: '',
  expected: '',
  cost: '',
  passed: true,
  type: 'DIAGNOSE',
})
const modal = ref<HTMLDialogElement>()

const available = computed(() => {
  const d = detail.value,
    me = session.user
  const items: Op[] = []
  if (!d || !me) return items
  const s = d.status
  if (me.role === 'REPORTER' && me.id === d.reporterId) {
    if (s === 'PENDING_TRIAGE') items.push('cancel', 'update')
    if (s === 'PENDING_VERIFY') items.push('verify')
  }
  if (
    me.role !== 'REPORTER' &&
    ['PENDING_TRIAGE', 'TRIAGED', 'IN_PROGRESS', 'PENDING_VERIFY'].includes(s)
  )
    items.push('ai-assess')
  if (me.role === 'ANALYST') {
    if (s === 'PENDING_TRIAGE') items.push('reject', 'triage')
    if (d.assigneeId === me.id && s === 'TRIAGED') items.push('start')
    if (d.assigneeId === me.id && s === 'IN_PROGRESS') items.push('actions', 'submit-verify')
  }
  if (me.role === 'ADMIN' && s === 'RESOLVED') items.push('close')
  return items
})

let detailSeq = 0
let timelineSeq = 0

async function fetchLatestRepair(targetUrl: string, seq: number) {
  try {
    const first = await api<Page<Entry>>(targetUrl + '/timeline', 'GET', { page: 1, size: 50 })
    if (seq !== detailSeq) return
    const totalPages = Math.max(1, Math.ceil(first.total / first.size))
    for (let page = totalPages; page >= 1; page--) {
      const pageData =
        page === 1
          ? first
          : await api<Page<Entry>>(targetUrl + '/timeline', 'GET', { page, size: 50 })
      if (seq !== detailSeq) return
      const repairs = pageData.items.filter(
        (e) => e.entryType === 'ACTION' && (e.verifyMethod || e.actionType === 'REPAIR'),
      )
      if (repairs.length) {
        latestRepair.value = repairs.at(-1)
        return
      }
    }
    latestRepair.value = undefined
  } catch {
    // 辅助信息拉取失败不阻断主详情展示
  }
}

async function fetchDetail(page = 1, notifyOnError = false) {
  const seq = ++detailSeq
  const targetUrl = url.value
  detailLoading.value = true
  detailError.value = ''
  try {
    const res = await api<Detail>(targetUrl, 'GET', { assessmentPage: page, assessmentSize: 5 })
    if (seq !== detailSeq) return
    detail.value = res
    if (res.status === 'PENDING_VERIFY') {
      fetchLatestRepair(targetUrl, seq)
    } else {
      latestRepair.value = undefined
    }
  } catch (e) {
    if (seq !== detailSeq) return
    const msg = e instanceof Error ? e.message : '暂时无法查看详情'
    detailError.value = msg
    if (notifyOnError) tell(msg, true)
  } finally {
    if (seq === detailSeq) detailLoading.value = false
  }
}

async function logs(page = 1) {
  const seq = ++timelineSeq
  timelineLoading.value = true
  try {
    const res = await api<Page<Entry>>(url.value + '/timeline', 'GET', { page, size: 8 })
    if (seq !== timelineSeq) return
    timeline.value = res
  } catch (e) {
    if (seq === timelineSeq) tell(e instanceof Error ? e.message : '时间轴读取失败', true)
  } finally {
    if (seq === timelineSeq) timelineLoading.value = false
  }
}

watch(
  () => props.id,
  () => {
    modal.value?.close()
    op.value = undefined
    modalError.value = ''
    tab.value = baseTabs[0]
    detail.value = undefined
    ++timelineSeq
    timelineLoading.value = false
    timeline.value = undefined
    latestRepair.value = undefined
    triageOptions.value = []
    fetchDetail(1)
  },
  { immediate: true },
)

watch(
  () => props.refreshToken,
  (val, prev) => {
    if (val === undefined || val === prev) return
    const assessmentPage = tab.value === baseTabs[1] ? detail.value?.assessments.page || 1 : 1
    fetchDetail(assessmentPage)
    if (tab.value === baseTabs[2]) logs(timeline.value?.page || 1)
  },
)

function changeTab(name: string) {
  tab.value = name
  if (name === baseTabs[2]) logs(1)
  else if (name === baseTabs[0] && detail.value && detail.value.assessments.page !== 1) fetchDetail(1)
}
function onDiscussionAssessed() {
  fetchDetail(1)
  emit('updated')
}

const firstLevel = computed(() => {
  const ticket = detail.value
  if (!ticket) return ''
  const history = ticket.assessments
  return (
    ticket.aiSeverity ??
    (history.page * history.size >= history.total ? history.items.at(-1)?.suggestedSeverity : '') ??
    ''
  )
})

const latestAssessment = computed(() => detail.value?.assessments.items[0])
const lifecycleSteps = computed(() => {
  const status = detail.value?.status
  if (!status) return []
  if (status === 'CANCELLED' || status === 'REJECTED') {
    return [
      { key: 'PENDING_TRIAGE' as State, label: states.PENDING_TRIAGE, kind: 'passed', dashed: true },
      {
        key: status,
        label: states[status],
        kind: status === 'REJECTED' ? 'halted' : 'halted-muted',
        dashed: false,
      },
    ]
  }
  const idx = lifecycle.indexOf(status)
  return lifecycle.map((step, i) => ({
    key: step,
    label: states[step],
    kind: i < idx ? 'passed' : i === idx ? 'current' : 'todo',
    dashed: false,
  }))
})
function actionIcon(type: keyof typeof actions) {
  if (type === 'REPAIR') return Wrench
  if (type === 'MITIGATE') return ShieldAlert
  if (type === 'NOTIFY') return Bell
  return Search
}
const assessmentPool = computed(() =>
  triageOptions.value.length ? triageOptions.value : (detail.value?.assessments.items ?? []),
)
const assessmentOptions = computed(() => [
  { value: 0, label: '默认首次建议 ' + firstLevel.value },
  ...assessmentPool.value.map((a) => ({
    value: a.id,
    label:
      '#' + a.id + ' · ' + a.suggestedSeverity + '（' + a.impactScore + ' 分）· ' + date(a.createdAt),
  })),
])
const reference = computed(
  () =>
    assessmentPool.value.find((x) => x.id === form.assessmentId)?.suggestedSeverity || firstLevel.value,
)

async function open(action: Op) {
  const d = detail.value!
  modalError.value = ''
  Object.assign(form, {
    text: action === 'update' ? d.description : '',
    level: firstLevel.value || 'P2',
    assessmentId: 0,
    method: '',
    expected: '',
    cost: '',
    passed: true,
    type: 'DIAGNOSE',
  })
  op.value = action
  triageOptions.value = d.assessments.items
  modal.value?.showModal()
  if (action === 'triage' && d.assessments.total > d.assessments.items.length) {
    try {
      const full = await api<Detail>(url.value, 'GET', { assessmentPage: 1, assessmentSize: 100 })
      triageOptions.value = full.assessments.items
    } catch {
      // 拉取完整评估列表失败时保留当前页选项
    }
  }
}

function save() {
  modalError.value = ''
  run(
    async () => {
      const action = op.value!,
        d = detail.value!,
        version = d.version
      const costMinutes = form.cost === '' ? undefined : Number(form.cost)
      const text = form.text.trim()
      const payload = {
        update: { version, description: text },
        cancel: { version, reason: text },
        reject: { version, reason: text },
        triage: {
          version,
          finalSeverity: form.level,
          assessmentId: form.assessmentId || undefined,
          triageReason: text || undefined,
        },
        start: { version, remark: text || undefined },
        close: { version, remark: text || undefined },
        actions: { actionType: form.type, actionDetail: text, costMinutes },
        'submit-verify': {
          version,
          repairSummary: text,
          verifyMethod: form.method,
          expectedResult: form.expected,
          costMinutes,
        },
        verify: { version, passed: form.passed, reason: text || undefined },
        'ai-assess': undefined,
      }[action]
      await api(
        action === 'update' ? url.value : url.value + '/' + action,
        action === 'update' ? 'PUT' : 'POST',
        payload,
      )
      modal.value?.close()
      tell(names[action] + '成功')
      emit('updated')
    },
    {
      onError(e) {
        const msg = e instanceof Error ? e.message : '操作失败'
        if (e instanceof ApiError && [40901, 40903].includes(e.code)) {
          modal.value?.close()
          tell(msg, true)
          emit('updated')
          return
        }
        // 校验或瞬时错误保留弹窗与已填表单，错误内嵌展示避免被 Top Layer 遮挡
        modalError.value = msg
      },
    },
  )
}
</script>
<template>
  <section class="detail stack" v-if="detail">
    <div class="dossier-head stack">
      <div class="row between">
        <div class="row" style="flex-wrap: wrap">
          <span class="mono">{{ detail.incidentNo }}</span
          ><StatusBadge :state="detail.status" />
        </div>
        <span class="tag lg" :class="detail.finalSeverity || ''">{{
          detail.finalSeverity || '未定级'
        }}</span>
      </div>
      <h2>{{ detail.title }}</h2>
      <div class="meta row">
        <span
          :title="`${detail.asset.assetCode} · 重要度 ${detail.asset.criticality}/5 · 响应 SLA ${detail.asset.slaResponseMin} 分钟`"
          ><Box />{{ detail.asset.assetName }}（{{ detail.asset.assetCode }}）</span
        ><span><UserRound />{{ detail.reporter.realName }}</span
        ><span :title="'发生时间 · ' + zone"><Clock />发生 {{ date(detail.occurredAt) }}</span>
      </div>
    </div>
    <ol class="lifecycle" aria-label="工单生命周期进度">
      <li
        v-for="(step, idx) in lifecycleSteps"
        :key="step.key"
        class="lc-step"
        :class="step.kind"
        :aria-current="step.kind === 'current' ? 'step' : undefined"
      >
        <span class="lc-node">
          <span class="lc-dot" aria-hidden="true">
            <Check v-if="step.kind === 'passed'" />
            <X v-else-if="step.kind === 'halted' || step.kind === 'halted-muted'" />
          </span>
          {{ step.label }}
        </span>
        <span
          v-if="idx < lifecycleSteps.length - 1"
          class="lc-line"
          :class="{ dashed: step.dashed }"
          aria-hidden="true"
        ></span>
      </li>
    </ol>
    <div class="tabs row" role="tablist" aria-label="工单详情视图">
      <button
        v-for="name in tabs"
        :key="name"
        type="button"
        role="tab"
        :aria-selected="tab === name"
        @click="changeTab(name)"
      >
        {{ name }}
      </button>
    </div>
    <div v-if="tab === baseTabs[0]" class="stack tab-body">
      <div class="md-body" v-html="renderMarkdown(detail.description)"></div>
      <div class="info-grid">
        <div class="info-cell">
          <small>当前处理人</small>
          <strong>{{ detail.assignee?.realName || '未认领' }}</strong>
        </div>
        <div class="info-cell">
          <small>{{ detail.finalSeverity ? '定级参考' : '首次建议' }}</small>
          <strong
            >{{ firstLevel || '暂无建议'
            }}<template v-if="detail.impactScore != null"> · {{ detail.impactScore }} 分</template></strong
          >
        </div>
        <div class="info-cell">
          <small>资产重要度 / SLA</small>
          <strong>{{ detail.asset.criticality }} / 5 · {{ detail.asset.slaResponseMin }} 分钟</strong>
        </div>
        <div class="info-cell">
          <small>上报时间</small>
          <strong class="mono">{{ date(detail.createdAt) }}</strong>
        </div>
        <div v-if="detail.resolvedAt" class="info-cell">
          <small>解决时间</small>
          <strong class="mono">{{ date(detail.resolvedAt) }}</strong>
        </div>
      </div>
      <div v-if="detail.triageReason" class="rule-hint">
        <b>定级理由：</b>
        <div class="md-body compact-md" v-html="renderMarkdown(detail.triageReason)"></div>
      </div>
      <div v-if="detail.status === 'PENDING_VERIFY' && latestRepair" class="verify-card stack">
        <strong class="row"><CheckCircle2 />待验证修复说明</strong>
        <div>
          <b>修复结论</b>
          <div class="md-body compact-md" v-html="renderMarkdown(latestRepair.actionDetail)"></div>
        </div>
        <div v-if="latestRepair.verifyMethod">
          <b>验证方法</b>
          <div class="md-body compact-md" v-html="renderMarkdown(latestRepair.verifyMethod)"></div>
        </div>
        <div v-if="latestRepair.expectedResult">
          <b>预期结果</b>
          <div class="md-body compact-md" v-html="renderMarkdown(latestRepair.expectedResult)"></div>
        </div>
      </div>
      <template v-if="latestAssessment">
        <div class="row between" style="flex-wrap: wrap; gap: 8px">
          <small
            >最近一次评估 #{{ latestAssessment.id }} · {{ date(latestAssessment.createdAt) }} ·
            {{ zone }}</small
          >
          <div class="row">
            <span v-if="latestAssessment.id === detail.referenceAssessmentId" class="pill">定级参考</span>
            <span v-else-if="detail.assessments.total > 1" class="pill">复评记录</span>
            <button
              v-if="session.role !== 'REPORTER'"
              type="button"
              class="link"
              @click="changeTab(discussTab)"
            >
              <MessageSquare />与 AI 讨论
            </button>
          </div>
        </div>
        <Advice :value="latestAssessment" />
      </template>
    </div>
    <div v-else-if="tab === baseTabs[1]" class="stack tab-body history">
      <div class="stack history-list" :key="detail.assessments.page">
        <p v-if="detailLoading && !detail.assessments.items.length" class="empty">正在读取评估历史…</p>
        <div v-for="(a, i) in detail.assessments.items" :key="a.id" class="stack">
          <small
            >#{{ a.id }} · {{ date(a.createdAt) }}
            {{
              (detail.assessments.page - 1) * detail.assessments.size + i + 1 ===
              detail.assessments.total
                ? '· 首次评估'
                : ''
            }}
            {{ a.id === detail.referenceAssessmentId ? '· 定级参考' : '' }}
            {{ a.isAdopted ? '· 已采纳' : '' }}</small
          >
          <Advice :value="a" />
        </div>
        <p v-if="!detailLoading && !detail.assessments.items.length" class="empty">暂无评估记录</p>
      </div>
      <Pager :busy="detailLoading" v-bind="detail.assessments" @change="fetchDetail($event, true)" />
    </div>
    <div v-else-if="tab === baseTabs[2]" class="stack tab-body history">
      <div class="stack history-list" :key="timeline?.page">
        <p v-if="timelineLoading && !timeline?.items.length" class="empty">正在读取处置时间轴…</p>
        <div v-if="timeline?.items.length" class="timeline">
          <div v-for="entry in timeline.items" :key="entry.entryType + entry.id" class="tl-item">
            <span
              class="tl-node"
              :class="entry.entryType === 'STATUS' ? 'status' : entry.actionType"
              aria-hidden="true"
            >
              <Flag v-if="entry.entryType === 'STATUS'" />
              <component :is="actionIcon(entry.actionType)" v-else />
            </span>
            <div class="tl-card stack">
              <div class="row between" style="flex-wrap: wrap">
                <div class="row" style="flex-wrap: wrap">
                  <b v-if="entry.entryType === 'STATUS'" class="row" style="gap: 6px">
                    <template v-if="entry.fromStatus"
                      ><StatusBadge :state="entry.fromStatus" /> <ArrowRight aria-hidden="true" />
                    </template>
                    <StatusBadge :state="entry.toStatus" />
                  </b>
                  <b v-else>{{ actions[entry.actionType] }}</b>
                  <span v-if="entry.costMinutes != null" class="pill"
                    >耗时 {{ entry.costMinutes }} 分钟</span
                  >
                </div>
                <small class="mono">{{ entry.operatorName }} · {{ date(entry.createdAt) }}</small>
              </div>
              <div
                v-if="entry.remark || entry.actionDetail"
                class="md-body compact-md"
                v-html="renderMarkdown(entry.remark || entry.actionDetail)"
              ></div>
              <div v-if="entry.verifyMethod" class="tl-verify">
                <div><b>验证方法：</b>{{ entry.verifyMethod }}</div>
                <div v-if="entry.expectedResult"><b>预期结果：</b>{{ entry.expectedResult }}</div>
              </div>
            </div>
          </div>
        </div>
        <p v-if="!timelineLoading && timeline && !timeline.items.length" class="empty">暂无时间轴记录</p>
      </div>
      <Pager :busy="timelineLoading" v-if="timeline" v-bind="timeline" @change="logs($event)" />
    </div>
    <div v-else class="tab-body">
      <AiDiscussionPanel
        :incident-id="detail.id"
        :can-discuss="canDiscuss"
        @assessed="onDiscussionAssessed"
        @view-history="changeTab(baseTabs[1])"
      />
    </div>
    <div v-if="available.length" class="row controls">
      <button
        v-for="(a, i) in available"
        :key="a"
        type="button"
        :disabled="busy"
        :class="i === available.length - 1 ? 'primary' : 'minor'"
        @click="open(a)"
      >
        {{ names[a] }}<ArrowRight v-if="i === available.length - 1" />
      </button>
    </div>
    <dialog
      ref="modal"
      class="overlay"
      @cancel="busy && $event.preventDefault()"
      @close="((op = undefined), (modalError = ''))"
    >
      <form v-if="op" class="stack" @submit.prevent="save">
        <div class="row between">
          <h3>{{ names[op] }}</h3>
          <button type="button" :disabled="busy" aria-label="关闭" @click="modal?.close()"><X /></button>
        </div>
        <p>{{ detail.title }}</p>
        <div v-if="modalError" class="alert" role="alert">{{ modalError }}</div>
        <div v-if="op === 'verify' && latestRepair" class="verify-card stack">
          <b>最新修复信息</b>
          <p>修复结论：{{ latestRepair.actionDetail }}</p>
          <p v-if="latestRepair.verifyMethod">验证方法：{{ latestRepair.verifyMethod }}</p>
          <p v-if="latestRepair.expectedResult">预期结果：{{ latestRepair.expectedResult }}</p>
        </div>
        <template v-if="op === 'triage'">
          <label
            >参考评估<UiSelect
              v-model="form.assessmentId"
              label="参考评估"
              :options="assessmentOptions"
              @change="form.level = reference"
          /></label>
          <label
            >最终等级<UiSelect v-model="form.level" label="最终等级" :options="levelOptions"
          /></label>
        </template>
        <label v-if="op === 'actions'"
          >处置方式<UiSelect v-model="form.type" label="处置方式" :options="actionOptions"
        /></label>
        <label v-if="op === 'verify'"
          >验证结论<UiSelect v-model="form.passed" label="验证结论" :options="verifyOptions"
        /></label>
        <p v-if="op === 'ai-assess'">复评会新增一条建议，保留原定级快照。</p>
        <label v-else
          >{{
            op === 'triage'
              ? reference !== form.level
                ? '定级理由（改级必填）'
                : '定级理由（选填）'
              : op === 'update'
                ? '故障描述'
                : op === 'actions'
                  ? '处置内容'
                  : op === 'submit-verify'
                    ? '修复结论'
                    : ['start', 'close'].includes(op)
                      ? '备注（选填）'
                      : op === 'verify'
                        ? form.passed
                          ? '验证说明（选填）'
                          : '打回原因（必填）'
                        : '原因'
          }}
          <textarea
            rows="3"
            v-model="form.text"
            :maxlength="op === 'update' ? 4000 : ['actions', 'submit-verify'].includes(op) ? 2000 : 500"
            :required="
              op === 'triage'
                ? reference !== form.level
                : op === 'verify'
                  ? !form.passed
                  : !['start', 'close'].includes(op)
            "
          ></textarea>
        </label>
        <template v-if="op === 'submit-verify'"
          ><label>验证方法<input required v-model.trim="form.method" maxlength="1000" /></label
          ><label>预期结果<input required v-model.trim="form.expected" maxlength="1000" /></label
        ></template>
        <label v-if="['actions', 'submit-verify'].includes(op)"
          >耗时（分钟，可选）<input type="number" min="0" step="1" v-model="form.cost"
        /></label>
        <button class="primary" :disabled="busy">{{ busy ? '提交中…' : '确认' + names[op] }}</button>
      </form>
    </dialog>
  </section>
  <div class="empty" v-else>
    {{ detailLoading ? '正在读取详情…' : detailError || '暂时无法查看详情' }}
  </div>
</template>
