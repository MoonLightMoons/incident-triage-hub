<script setup lang="ts">
import { ref, computed, reactive } from 'vue'
import { Box, UserRound, Clock, History, X, ArrowRight } from 'lucide-vue-next'
import { useSession, useTask, api, tell, ApiError } from './api'
import { states, levels, actions, date, zone, type Detail, type Entry, type Page } from './domain'
import Advice from './Advice.vue'
import Pager from './Pager.vue'
const props = defineProps<{ id: number }>(),
  emit = defineEmits<{ updated: [] }>()
const session = useSession(),
  { busy, run } = useTask()
const url = '/incidents/' + props.id
const detail = ref<Detail>(),
  timeline = ref<Page<Entry>>(),
  tab = ref('概览')
const tabs = ['概览', '评估历史', '处置时间轴']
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
async function fetchDetail(page = 1) {
  detail.value = await api<Detail>(url, 'GET', { assessmentPage: page, assessmentSize: 5 })
}
async function logs(page = 1) {
  timeline.value = await api<Page<Entry>>(url + '/timeline', 'GET', { page, size: 8 })
}
run(() => fetchDetail())
function changeTab(name: string) {
  if (busy.value) return
  tab.value = name
  if (name === tabs[2]) run(() => logs())
  else if (name === tabs[0] && detail.value?.assessments.page !== 1) run(() => fetchDetail())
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
const reference = computed(
  () =>
    detail.value?.assessments.items.find((x) => x.id === form.assessmentId)?.suggestedSeverity ||
    firstLevel.value,
)
function open(action: Op) {
  const d = detail.value!
  Object.assign(form, {
    text: action === 'update' ? d.description : '',
    level: firstLevel.value,
    assessmentId: 0,
    method: '',
    expected: '',
    cost: '',
    passed: true,
    type: 'DIAGNOSE',
  })
  op.value = action
  modal.value?.showModal()
}
function save() {
  run(async () => {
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
      start: { version, remark: text },
      close: { version, remark: text },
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
    try {
      await api(
        action === 'update' ? url : url + '/' + action,
        action === 'update' ? 'PUT' : 'POST',
        payload,
      )
      modal.value?.close()
      tell(names[action] + '成功')
      emit('updated')
    } catch (e) {
      modal.value?.close()
      if (e instanceof ApiError && [40901, 40903].includes(e.code)) emit('updated')
      throw e
    }
  })
}
</script>
<template>
  <section class="detail stack" v-if="detail">
    <div class="row between">
      <div class="row">
        <span class="mono">{{ detail.incidentNo }}</span
        ><span class="status">{{ states[detail.status] }}</span>
      </div>
      <span class="tag" :class="detail.finalSeverity || ''">{{ detail.finalSeverity || '未定级' }}</span>
    </div>
    <h2>{{ detail.title }}</h2>
    <div class="meta row">
      <span><Box />{{ detail.asset.assetName }}</span
      ><span><UserRound />{{ detail.reporter.realName }}</span
      ><span :title="zone"><Clock />{{ date(detail.occurredAt) }}</span>
    </div>
    <div class="tabs row">
      <button v-for="name in tabs" :key="name" :aria-pressed="tab === name" @click="changeTab(name)">
        {{ name }}
      </button>
    </div>
    <div v-if="tab === tabs[0]" class="stack">
      <p>{{ detail.description }}</p>
      <div class="info row">
        <span>处理人 · {{ detail.assignee?.realName || '未认领' }}</span
        ><span
          >{{ detail.finalSeverity ? '定级参考' : '首次建议' }} · {{ firstLevel || '暂无建议'
          }}<template v-if="detail.impactScore != null"> / {{ detail.impactScore }} 分</template></span
        >
      </div>
      <p v-if="detail.triageReason">定级理由 · {{ detail.triageReason }}</p>
      <Advice v-if="detail.assessments.items[0]" :value="detail.assessments.items[0]" />
      <small v-if="detail.assessments.items.length"
        >最近一次评估 · {{ date(detail.assessments.items[0]?.createdAt || detail.createdAt) }} ·
        {{ zone }}</small
      >
    </div>
    <div v-else-if="tab === tabs[1]" class="stack">
      <div v-for="(a, i) in detail.assessments.items" :key="a.id" class="stack">
        <small
          >#{{ a.id }} · {{ date(a.createdAt) }}
          {{
            (detail.assessments.page - 1) * detail.assessments.size + i + 1 === detail.assessments.total
              ? '· 首次评估'
              : ''
          }}
          {{ a.id === detail.referenceAssessmentId ? '· 定级参考' : '' }}
          {{ a.isAdopted ? '· 已采纳' : '' }}</small
        >
        <Advice :value="a" />
      </div>
      <Pager v-bind="detail.assessments" @change="run(() => fetchDetail($event))" />
    </div>
    <div v-else class="stack">
      <div v-for="entry in timeline?.items" :key="entry.entryType + entry.id" class="entry">
        <b>{{ entry.entryType === 'STATUS' ? states[entry.toStatus] : actions[entry.actionType] }}</b>
        <small> · {{ entry.operatorName }} · {{ date(entry.createdAt) }}</small>
        <p>{{ entry.remark || entry.actionDetail }}</p>
        <p v-if="entry.verifyMethod">
          验证方法 · {{ entry.verifyMethod }}<br />预期 · {{ entry.expectedResult }}
        </p>
        <small v-if="entry.costMinutes != null">{{ entry.costMinutes }} 分钟</small>
      </div>
      <Pager v-if="timeline" v-bind="timeline" @change="run(() => logs($event))" />
    </div>
    <div class="row controls">
      <button class="link" v-if="tab !== tabs[2]" @click="changeTab(tabs[2])"><History />时间轴</button>
      <button
        v-for="(a, i) in available"
        :key="a"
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
      @close="op = undefined"
    >
      <form v-if="op" class="stack" @submit.prevent="save">
        <div class="row between">
          <h3>{{ names[op] }}</h3>
          <button type="button" :disabled="busy" aria-label="关闭" @click="modal?.close()"><X /></button>
        </div>
        <p>{{ detail.title }}</p>
        <template v-if="op === 'triage'">
          <label
            >参考评估<select v-model="form.assessmentId" @change="form.level = reference">
              <option :value="0">默认首次建议 {{ firstLevel }}</option>
              <option v-for="a in detail.assessments.items" :key="a.id" :value="a.id">
                #{{ a.id }} · {{ a.suggestedSeverity }} · {{ date(a.createdAt) }}
              </option>
            </select></label
          >
          <small v-if="detail.assessments.total > 5">可在评估历史翻页，选择对应页的记录。</small>
          <label
            >最终等级<select v-model="form.level" required>
              <option v-for="l in levels" :key="l">{{ l }}</option>
            </select></label
          ></template
        >
        <label v-if="op === 'actions'"
          >处置方式<select v-model="form.type">
            <option v-for="(v, k) in actions" :value="k" :key="k">{{ v }}</option>
          </select></label
        >
        <label v-if="op === 'verify'"
          >验证结论<select v-model="form.passed">
            <option :value="true">验证通过</option>
            <option :value="false">打回处置</option>
          </select></label
        >
        <p v-if="op === 'ai-assess'">复评会新增一条建议，保留原定级。</p>
        <label v-else
          >{{
            op === 'triage'
              ? '定级理由'
              : op === 'update'
                ? '故障描述'
                : op === 'actions'
                  ? '处置内容'
                  : op === 'submit-verify'
                    ? '修复结论'
                    : ['start', 'close'].includes(op)
                      ? '备注（选填）'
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
          >耗时（分钟，可选）<input type="number" min="0" v-model="form.cost"
        /></label>
        <button class="primary" :disabled="busy">{{ busy ? '提交中…' : '确认' + names[op] }}</button>
      </form>
    </dialog>
  </section>
  <div class="empty" v-else>{{ busy ? '正在读取详情…' : '暂时无法查看详情' }}</div>
</template>
