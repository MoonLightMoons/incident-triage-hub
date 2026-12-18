<script setup lang="ts">
import { ref, computed } from 'vue'
import { Target, CheckCheck, Sparkles, Timer } from 'lucide-vue-next'
import { api, useTask } from './api'
import StatusBadge from './StatusBadge.vue'
import { levels, windowParams, zone, localInput, durationText, type State } from './domain'

interface Summary {
  finalSeverity: string
  status: State
  count: number
  avgImpactScore: number | null
}
interface Risk {
  assetId: number
  assetName: string
  incidentCount: number
  resolvedSampleCount: number
  avgRecoverySeconds: number | null
}
interface Rate {
  triagedCount: number
  matchedCount: number
  assessmentCount: number
  avgLatencyMs: number | null
  consistencyRate: number | null
}

type Preset = 'all' | '7d' | '30d' | 'month' | 'custom'

const from = ref(''),
  to = ref(''),
  preset = ref<Preset>('all'),
  loaded = ref(false),
  errorText = ref('')
const summary = ref<Summary[]>([]),
  risks = ref<Risk[]>([]),
  rate = ref<Rate>()
const { run, busy } = useTask()

const totalSummaryCount = computed(() => summary.value.reduce((acc, s) => acc + s.count, 0))
const maxRiskCount = computed(() => Math.max(1, ...risks.value.map((r) => r.incidentCount)))
const severityTotals = computed(() => {
  const total = totalSummaryCount.value
  if (!total) return []
  return levels
    .map((level) => {
      const count = summary.value
        .filter((s) => s.finalSeverity === level)
        .reduce((acc, s) => acc + s.count, 0)
      return { level, count, pct: (count / total) * 100 }
    })
    .filter((item) => item.count > 0)
})

const ringRadius = 19
const ringCircumference = 2 * Math.PI * ringRadius
const ringOffset = computed(() => {
  const r = rate.value?.consistencyRate
  if (r === null || r === undefined) return ringCircumference
  return ringCircumference * (1 - Math.max(0, Math.min(1, r)))
})

function applyPreset(kind: Exclude<Preset, 'custom'>) {
  preset.value = kind
  const now = new Date()
  if (kind === 'all') {
    from.value = ''
    to.value = ''
  } else if (kind === '7d') {
    from.value = localInput(now.getTime() - 7 * 86400_000)
    to.value = localInput(now.getTime())
  } else if (kind === '30d') {
    from.value = localInput(now.getTime() - 30 * 86400_000)
    to.value = localInput(now.getTime())
  } else {
    const start = new Date(now.getFullYear(), now.getMonth(), 1, 0, 0, 0)
    from.value = localInput(start.getTime())
    to.value = localInput(now.getTime())
  }
  load()
}

function load() {
  errorText.value = ''
  run(
    async () => {
      const p = windowParams(from.value, to.value)
      const [s, r, a] = await Promise.all([
        api<Summary[]>('/stats/severity-summary', 'GET', p),
        api<Risk[]>('/stats/high-risk-assets', 'GET', p),
        api<Rate>('/stats/ai-adoption-rate', 'GET', p),
      ])
      summary.value = s
      risks.value = r
      rate.value = a
      loaded.value = true
    },
    {
      onError(e) {
        errorText.value = e instanceof Error ? e.message : '报表加载失败'
      },
    },
  )
}

load()
</script>
<template>
  <div class="titlebar">
    <span class="eyebrow">TELEMETRY &amp; INSIGHTS</span>
    <h1>统计报表</h1>
    <small>按工单创建时间统计，含起点、不含终点 · {{ zone }}</small>
  </div>
  <div class="stack">
    <form class="panel stack" @submit.prevent="((preset = 'custom'), load())">
      <div class="row between tools">
        <div class="chips" role="group" aria-label="快捷时间窗">
          <button
            type="button"
            class="chip"
            :aria-pressed="preset === 'all'"
            :disabled="busy"
            @click="applyPreset('all')"
          >
            全部时间
          </button>
          <button
            type="button"
            class="chip"
            :aria-pressed="preset === '7d'"
            :disabled="busy"
            @click="applyPreset('7d')"
          >
            近 7 天
          </button>
          <button
            type="button"
            class="chip"
            :aria-pressed="preset === '30d'"
            :disabled="busy"
            @click="applyPreset('30d')"
          >
            近 30 天
          </button>
          <button
            type="button"
            class="chip"
            :aria-pressed="preset === 'month'"
            :disabled="busy"
            @click="applyPreset('month')"
          >
            本月至今
          </button>
        </div>
        <div class="row tools">
          <input
            aria-label="开始时间"
            type="datetime-local"
            v-model="from"
            @input="preset = 'custom'"
          />至<input
            type="datetime-local"
            aria-label="结束时间"
            v-model="to"
            @input="preset = 'custom'"
          />
          <button class="primary" :disabled="busy">{{ busy ? '统计中…' : '查询' }}</button>
        </div>
      </div>
      <div v-if="errorText" class="alert" role="alert">{{ errorText }}</div>
    </form>

    <p v-if="busy && !loaded" class="panel empty">正在加载统计数据…</p>
    <template v-else>
      <div class="metrics" v-if="rate">
        <div class="panel kpi-card">
          <div class="kpi-top">
            <span>定级一致率</span>
            <Target aria-hidden="true" />
          </div>
          <div class="kpi-ring-row">
            <h2>
              {{
                rate.consistencyRate === null ? '无样本' : (rate.consistencyRate * 100).toFixed(2) + '%'
              }}
            </h2>
            <svg
              v-if="rate.consistencyRate !== null"
              class="mini-ring"
              viewBox="0 0 48 48"
              aria-hidden="true"
            >
              <circle cx="24" cy="24" :r="ringRadius" fill="none" stroke="#e4eef5" stroke-width="5" />
              <circle
                cx="24"
                cy="24"
                :r="ringRadius"
                fill="none"
                stroke="#0369a1"
                stroke-width="5"
                stroke-linecap="round"
                :stroke-dasharray="ringCircumference"
                :stroke-dashoffset="ringOffset"
              />
            </svg>
          </div>
        </div>
        <div class="panel kpi-card">
          <div class="kpi-top">
            <span>一致 / 已定级</span>
            <CheckCheck aria-hidden="true" />
          </div>
          <h2>{{ rate.matchedCount }} / {{ rate.triagedCount }}</h2>
        </div>
        <div class="panel kpi-card">
          <div class="kpi-top">
            <span>评估次数</span>
            <Sparkles aria-hidden="true" />
          </div>
          <h2>{{ rate.assessmentCount }}</h2>
        </div>
        <div class="panel kpi-card">
          <div class="kpi-top">
            <span>平均评估耗时</span>
            <Timer aria-hidden="true" />
          </div>
          <h2>{{ rate.avgLatencyMs === null ? '无样本' : rate.avgLatencyMs.toFixed(2) + ' ms' }}</h2>
        </div>
      </div>
      <div class="pair reports">
        <section class="panel stack">
          <div class="row between">
            <h3>等级分布</h3>
            <small class="mono">共 {{ totalSummaryCount }} 件已定级</small>
          </div>
          <div v-if="severityTotals.length" class="spectrum">
            <div class="spectrum-bar" aria-hidden="true">
              <span
                v-for="item in severityTotals"
                :key="item.level"
                class="spectrum-seg"
                :class="item.level"
                :style="{ width: item.pct + '%' }"
                :title="`${item.level}: ${item.count} 件 (${item.pct.toFixed(1)}%)`"
              ></span>
            </div>
            <div class="spectrum-legend">
              <span v-for="item in severityTotals" :key="'l-' + item.level">
                <i class="spectrum-dot" :class="item.level"></i>
                <b>{{ item.level }}</b> {{ item.count }} 件（{{ item.pct.toFixed(1) }}%）
              </span>
            </div>
          </div>
          <div class="scroll">
            <table>
              <thead>
                <tr>
                  <th>等级</th>
                  <th>当前状态</th>
                  <th>数量</th>
                  <th>占比</th>
                  <th>平均影响分</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="s in summary" :key="s.finalSeverity + s.status">
                  <td>
                    <span :class="s.finalSeverity" class="tag">{{ s.finalSeverity }}</span>
                  </td>
                  <td><StatusBadge :state="s.status" /></td>
                  <td class="mono">{{ s.count }}</td>
                  <td>
                    <div
                      class="bar"
                      :title="((s.count / Math.max(1, totalSummaryCount)) * 100).toFixed(1) + '%'"
                    >
                      <div
                        class="bar-fill"
                        :class="s.finalSeverity"
                        :style="{ width: (s.count / Math.max(1, totalSummaryCount)) * 100 + '%' }"
                      ></div>
                    </div>
                  </td>
                  <td class="mono">
                    {{ s.avgImpactScore === null ? '无样本' : s.avgImpactScore.toFixed(2) }}
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-if="!summary.length" class="empty">暂无已定级工单</p>
        </section>
        <section class="panel stack">
          <div class="row between">
            <h3>高风险资产 · 前五名</h3>
            <small class="mono">TOP 5</small>
          </div>
          <div class="scroll">
            <table>
              <thead>
                <tr>
                  <th>资产</th>
                  <th>故障数</th>
                  <th>恢复样本</th>
                  <th>平均恢复耗时</th>
                </tr>
              </thead>
              <tbody>
                <tr v-for="(a, idx) in risks" :key="a.assetId">
                  <td>
                    <span class="rank-badge" :class="'top-' + (idx + 1)">0{{ idx + 1 }}</span
                    >{{ a.assetName }}
                  </td>
                  <td>
                    <span class="mono">{{ a.incidentCount }}</span>
                    <div class="bar" aria-hidden="true">
                      <div
                        class="bar-fill"
                        :style="{ width: (a.incidentCount / maxRiskCount) * 100 + '%' }"
                      ></div>
                    </div>
                  </td>
                  <td class="mono">{{ a.resolvedSampleCount }}</td>
                  <td>
                    <template v-if="a.avgRecoverySeconds === null">无样本</template>
                    <template v-else>
                      <span class="mono">{{ a.avgRecoverySeconds.toFixed(2) }} 秒</span>
                      <span v-if="durationText(a.avgRecoverySeconds)" class="sub">{{
                        durationText(a.avgRecoverySeconds)
                      }}</span>
                    </template>
                  </td>
                </tr>
              </tbody>
            </table>
          </div>
          <p v-if="!risks.length" class="empty">暂无故障记录</p>
        </section>
      </div>
    </template>
  </div>
</template>
