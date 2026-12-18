<script setup lang="ts">
import { ref, computed, watch } from 'vue'
import { GripVertical, RotateCcw, X, Clock } from 'lucide-vue-next'
import { api, useSession, useTask, tell } from './api'
import { type Rule } from './domain'
import LocalRulesPanel from './LocalRulesPanel.vue'
import LlmConfigPanel from './LlmConfigPanel.vue'

const session = useSession()
const admin = computed(() => session.role === 'ADMIN')
const activeTab = ref<'severity' | 'local' | 'llm'>('severity')

const rules = ref<Rule[]>([]),
  selected = ref<Rule>(),
  cuts = ref<number[]>(),
  bar = ref<HTMLElement>(),
  drag = ref<{ index: number; pointer: number; x: number; start: number }>(),
  modal = ref<HTMLDialogElement>(),
  loading = ref(false),
  loadError = ref(''),
  modalError = ref('')
const { run, busy } = useTask()

async function fetchRules() {
  loading.value = true
  loadError.value = ''
  try {
    rules.value = await api<Rule[]>('/severity-rules')
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : '分级规则加载失败'
    tell(loadError.value, true)
  } finally {
    loading.value = false
  }
}

fetchRules()

function edit(rule: Rule) {
  modalError.value = ''
  selected.value = { ...rule }
  modal.value?.showModal()
}

// 从高分到低分排列，分界点取高一档的最低分。0 到 100 共 101 个整数。
const saved = computed(() => rules.value.slice(0, -1).map((r) => r.scoreMin))
const boundaries = computed(() => cuts.value ?? saved.value)
// 仅当手柄的实际间距不足时才上下错开，留足 44px 安全宽距，窄屏也能分别抓住三个分界点。
const gap = ref(0)
watch(bar, (element, _, onCleanup) => {
  if (!element) return
  const observer = new ResizeObserver(([entry]) => {
    gap.value = (44 * 101) / Math.max(1, entry.contentRect.width)
  })
  observer.observe(element)
  onCleanup(() => observer.disconnect())
})
const near01 = computed(() => boundaries.value.length >= 2 && boundaries.value[0] - boundaries.value[1] < gap.value)
const near12 = computed(() => boundaries.value.length >= 3 && boundaries.value[1] - boundaries.value[2] < gap.value)
const crowded = computed(() => boundaries.value.length >= 3 && boundaries.value[0] - boundaries.value[2] < gap.value)
const dirty = computed(() => boundaries.value.some((n, i) => n !== saved.value[i]))
const bands = computed(() =>
  rules.value.map((rule, i) => ({
    ...rule,
    scoreMin: boundaries.value[i] ?? 0,
    scoreMax: (boundaries.value[i - 1] ?? 101) - 1,
  })),
)

function min(i: number) {
  return (boundaries.value[i + 1] ?? 0) + 1
}
function max(i: number) {
  return (boundaries.value[i - 1] ?? 101) - 1
}
function adjust(i: number, value: number) {
  if (busy.value || !admin.value) return
  const next = [...boundaries.value]
  next[i] = Math.max(min(i), Math.min(max(i), Math.round(value)))
  cuts.value = next.some((n, index) => n !== saved.value[index]) ? next : undefined
}

function begin(e: PointerEvent, i: number) {
  if (e.button !== 0 || drag.value || busy.value) return
  const handle = e.currentTarget as HTMLElement
  handle.setPointerCapture(e.pointerId)
  drag.value = { index: i, pointer: e.pointerId, x: e.clientX, start: boundaries.value[i] }
}
function move(e: PointerEvent) {
  const d = drag.value
  if (!d || d.pointer !== e.pointerId || !bar.value) return
  adjust(d.index, d.start - ((e.clientX - d.x) * 101) / bar.value.clientWidth)
}
function end(e: PointerEvent) {
  if (drag.value?.pointer === e.pointerId) drag.value = undefined
}
function key(e: KeyboardEvent, i: number) {
  const current = boundaries.value[i]
  const keys: Record<string, number> = {
    ArrowLeft: current + 1,
    ArrowRight: current - 1,
    ArrowUp: current + 1,
    ArrowDown: current - 1,
    Home: min(i),
    End: max(i),
  }
  if (!(e.key in keys)) return
  e.preventDefault()
  adjust(i, keys[e.key])
}

function saveBands() {
  if (!dirty.value || drag.value) return
  run(async () => {
    const scoreBands = bands.value.map(({ severityCode, scoreMin, scoreMax }) => ({
      severityCode,
      scoreMin,
      scoreMax,
    }))
    rules.value = await api<Rule[]>('/severity-rules/' + rules.value[0].id, 'PUT', { scoreBands })
    cuts.value = undefined
    tell('四档影响分区间已更新')
  })
}

function save() {
  modalError.value = ''
  run(
    async () => {
      const { id, severityName, slaResolveHours, aiPromptHint } = selected.value!
      rules.value = await api<Rule[]>('/severity-rules/' + id, 'PUT', {
        severityName,
        slaResolveHours: Number(slaResolveHours),
        aiPromptHint,
      })
      modal.value?.close()
      tell('分级规则已更新')
    },
    {
      onError(e) {
        modalError.value = e instanceof Error ? e.message : '规则保存失败'
      },
    },
  )
}
</script>
<template>
  <div class="titlebar row between" style="flex-wrap: wrap; gap: 14px">
    <div>
      <span class="eyebrow">SEVERITY MATRIX</span>
      <h1>分级规则</h1>
      <small>四档分数区间、处置时限与本地规则评分参数</small>
    </div>
    <div class="rule-tabs" role="tablist" aria-label="规则配置页签">
      <button
        type="button"
        role="tab"
        :aria-selected="activeTab === 'severity'"
        @click="activeTab = 'severity'"
      >
        四档分数区间
      </button>
      <button
        type="button"
        role="tab"
        :aria-selected="activeTab === 'local'"
        @click="activeTab = 'local'"
      >
        本地评分规则
      </button>
      <button
        type="button"
        role="tab"
        :aria-selected="activeTab === 'llm'"
        @click="activeTab = 'llm'"
      >
        AI 模型配置
      </button>
    </div>
  </div>
  <LocalRulesPanel v-if="activeTab === 'local'" />
  <LlmConfigPanel v-else-if="activeTab === 'llm'" />
  <div v-else class="stack">
    <section v-if="rules.length" class="panel stack distribution">
      <div class="row between">
        <div>
          <h3>影响分区间分布</h3>
          <small v-if="admin">拖动分界点调整区间，方向键可微调 1 分</small>
        </div>
        <div v-if="admin" class="row">
          <button type="button" class="minor" :disabled="busy || !dirty" @click="cuts = undefined">
            <RotateCcw />还原
          </button>
          <button type="button" class="primary" :disabled="busy || !dirty" @click="saveBands">
            保存区间
          </button>
        </div>
      </div>
      <div class="scale" :class="{ editable: admin }">
        <div class="scale-ends" aria-hidden="true">
          <span>100 分（高危）</span>
          <span>0 分（低危）</span>
        </div>
        <div ref="bar" class="band-bar" :class="{ crowded, moving: drag }">
          <span
            v-for="r in bands"
            :key="r.id"
            class="band-seg"
            :class="r.severityCode"
            :style="{ width: ((r.scoreMax - r.scoreMin + 1) / 101) * 100 + '%' }"
            :title="r.severityCode + ' · ' + r.scoreMin + '–' + r.scoreMax + ' 分'"
          >
          </span>
          <template v-if="admin">
            <button
              v-for="(cut, i) in boundaries"
              :key="i"
              type="button"
              role="slider"
              :aria-label="bands[i].severityCode + ' 最低分'"
              :aria-valuemin="min(i)"
              :aria-valuemax="max(i)"
              :aria-valuenow="cut"
              :aria-valuetext="cut + ' 分'"
              :disabled="busy"
              class="handle"
              :class="{
                dragging: drag?.index === i,
                lowered: i === 1 && (near01 || near12),
                raised: i === 2 && crowded,
              }"
              :style="{ left: ((101 - cut) / 101) * 100 + '%' }"
              @pointerdown="begin($event, i)"
              @pointermove="move"
              @lostpointercapture="end"
              @keydown="key($event, i)"
            >
              <GripVertical aria-hidden="true" /><span>{{ cut }}</span>
            </button>
          </template>
        </div>
      </div>
      <div class="legend">
        <div class="row" v-for="r in bands" :key="r.id">
          <span class="tag" :class="r.severityCode">{{ r.severityCode }}</span>
          <b class="mono">{{ r.scoreMin }}–{{ r.scoreMax }} 分</b>
        </div>
      </div>
    </section>
    <p v-if="loading && !rules.length" class="panel empty">正在读取分级规则…</p>
    <div v-else-if="loadError && !rules.length" class="panel stack">
      <div class="alert">{{ loadError }}</div>
      <button type="button" class="minor" @click="fetchRules">重新加载</button>
    </div>
    <div v-else class="pair">
      <section
        class="panel stack rule-card"
        v-for="(r, i) in bands"
        :class="[
          r.severityCode,
          { changed: rules[i].scoreMin !== r.scoreMin || rules[i].scoreMax !== r.scoreMax },
        ]"
        :key="r.id"
      >
        <div class="row between">
          <h3 class="row">
            <span class="tag" :class="r.severityCode">{{ r.severityCode }}</span
            >{{ r.severityName }}
          </h3>
          <button v-if="admin" type="button" class="link" :disabled="busy" @click="edit(r)">
            编辑规则
          </button>
        </div>
        <div class="rule-score-hero">
          <div class="rule-range">{{ r.scoreMin }} – {{ r.scoreMax }}<small>分</small></div>
          <span class="pill"><Clock />{{ r.slaResolveHours }} 小时内解决</span>
        </div>
        <p class="rule-hint">{{ r.aiPromptHint || '暂无评估提示说明' }}</p>
      </section>
    </div>
  </div>
  <dialog ref="modal" @cancel="busy && $event.preventDefault()" @close="modalError = ''">
    <form v-if="selected" class="stack" @submit.prevent="save">
      <div class="row between">
        <h3>编辑 {{ selected.severityCode }} 规则</h3>
        <button type="button" :disabled="busy" aria-label="关闭" @click="modal?.close()"><X /></button>
      </div>
      <div v-if="modalError" class="alert" role="alert">{{ modalError }}</div>
      <div class="pair">
        <label>名称<input maxlength="32" required v-model.trim="selected.severityName" /></label
        ><label
          >时限（小时）<input required type="number" min="1" step="1" v-model="selected.slaResolveHours"
        /></label>
      </div>
      <label>评估提示<textarea maxlength="500" v-model="selected.aiPromptHint"></textarea></label>
      <div class="row between">
        <button type="button" class="minor" :disabled="busy" @click="modal?.close()">取消</button
        ><button class="primary" :disabled="busy">{{ busy ? '保存中…' : '保存规则' }}</button>
      </div>
    </form>
  </dialog>
</template>

<style scoped>
.rule-tabs {
  display: inline-flex;
  padding: 4px;
  border-radius: 12px;
  background: #ebf2f7;
  border: 1px solid var(--line);
  gap: 4px;
}
.rule-tabs button {
  padding: 7px 15px;
  border-radius: 9px;
  font-size: 13.5px;
  font-weight: 560;
  color: var(--ink-2);
}
.rule-tabs button[aria-selected='true'] {
  background: #fff;
  color: var(--sea);
  font-weight: 650;
  box-shadow: 0 1px 4px rgba(12, 46, 74, 0.1);
}
.distribution > .between {
  flex-wrap: wrap;
  gap: 14px;
}
.distribution small {
  display: block;
  margin-top: 5px;
}
.scale {
  padding: 4px 6px 6px;
}
.scale.editable {
  padding: 6px 18px 50px;
}
.scale-ends {
  display: flex;
  justify-content: space-between;
  font-family: Consolas, monospace;
  font-size: 11.5px;
  color: var(--muted);
  margin-bottom: 42px;
}
.scale:not(.editable) .scale-ends {
  margin-bottom: 8px;
}
.band-bar {
  position: relative;
  display: flex;
  height: 22px;
  border-radius: 7px;
  user-select: none;
}
.band-seg:first-child {
  border-radius: 7px 0 0 7px;
}
.band-seg.P0 {
  background: #da4853;
}
.band-seg.P1 {
  background: #ee952b;
}
.band-seg.P2 {
  background: #108cc3;
}
.band-seg.P3 {
  background: #87a4ba;
  border-radius: 0 7px 7px 0;
}
.handle {
  position: absolute;
  top: 50%;
  transform: translate(-50%, -50%);
  height: 36px;
  width: 24px;
  border-radius: 8px;
  border: 1px solid #c5d6e2;
  background: #fff;
  box-shadow: 0 2px 7px rgba(15, 45, 70, 0.18);
  color: #446680;
  cursor: ew-resize;
  touch-action: none;
  z-index: 1;
}
.handle:active {
  transform: translate(-50%, -50%);
}
.band-bar:not(.moving) .handle {
  transition:
    left 0.2s ease,
    top 0.18s ease,
    width 0.18s ease,
    height 0.18s ease,
    box-shadow 0.2s ease;
}
.band-bar:not(.moving) .band-seg {
  transition: width 0.2s ease;
}
.handle span {
  position: absolute;
  bottom: calc(100% + 5px);
  padding: 1px 6px;
  color: var(--ink);
  font-family: Consolas, monospace;
  font-weight: 680;
  font-size: 12.5px;
  border-radius: 6px;
  pointer-events: none;
  transition:
    background 0.15s,
    color 0.15s,
    transform 0.15s;
}
.handle.raised {
  top: -23px;
}
.handle.lowered {
  top: calc(100% + 23px);
}
.handle.raised::after,
.handle.lowered::after {
  content: '';
  position: absolute;
  left: 50%;
  transform: translateX(-50%);
  width: 2px;
  height: 11px;
  background: #6499ba;
  pointer-events: none;
}
.handle.raised::after {
  top: 100%;
}
.handle.lowered::after {
  bottom: 100%;
}
.handle:is(.raised, .lowered),
.crowded .handle {
  height: 26px;
  width: 36px;
  border-radius: 999px;
}
.handle:is(.raised, .lowered) span,
.crowded .handle span {
  position: static;
  bottom: auto;
  padding: 0;
  transform: none;
  background: transparent;
}
.handle:is(.raised, .lowered) svg,
.crowded .handle svg {
  display: none;
}
.handle:is(:hover, :focus-visible) {
  z-index: 2;
  color: var(--sea);
  border-color: #0c91c5;
  box-shadow:
    0 0 0 4px rgba(3, 105, 161, 0.16),
    0 3px 10px rgba(15, 45, 70, 0.22);
}
.handle.dragging {
  z-index: 3;
  color: var(--sea);
  border-color: var(--sea);
  box-shadow:
    0 0 0 5px rgba(3, 105, 161, 0.22),
    0 4px 12px rgba(15, 45, 70, 0.26);
}
.handle:not(.raised):not(.lowered):is(:hover, :focus-visible, .dragging) span {
  color: #fff;
  background: var(--sea);
  transform: translateY(-2px);
}
.crowded .handle:is(:hover, :focus-visible, .dragging),
.handle:is(.raised, .lowered):is(:hover, :focus-visible, .dragging) {
  background: var(--sea);
  border-color: var(--sea);
  color: #fff;
}
.crowded .handle:is(:hover, :focus-visible, .dragging) span,
.handle:is(.raised, .lowered):is(:hover, :focus-visible, .dragging) span {
  color: #fff;
  background: transparent;
  transform: none;
}
.handle:is(.raised, .lowered):is(:hover, :focus-visible, .dragging)::after {
  background: var(--sea);
}
.legend {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 12px;
}
.legend .row {
  justify-content: center;
}
.rule-card {
  transition:
    border-color 0.2s,
    box-shadow 0.2s;
}
.rule-card.changed {
  border-color: #64b2d9;
  box-shadow: 0 4px 18px #0369a110;
}
@media (max-width: 760px) {
  .legend {
    grid-template-columns: repeat(2, 1fr);
    font-size: 13px;
  }
  .scale.editable {
    padding-bottom: 30px;
  }
}
</style>
