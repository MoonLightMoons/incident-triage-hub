<script setup lang="ts">
import { ref } from 'vue'
import { api, useTask } from './api'
import { windowParams, states, zone, type State } from './domain'
interface Summary {
  finalSeverity: string
  status: State
  count: number
  avgImpactScore: number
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
const from = ref(''),
  to = ref('')
const summary = ref<Summary[]>([]),
  risks = ref<Risk[]>([]),
  rate = ref<Rate>()
const { run, busy } = useTask()
function reset(){
  from.value = to.value = ''
  load()
}
function load() {
  run(async () => {
    const p = windowParams(from.value, to.value)
    const [s, r, a] = await Promise.all([
      api<Summary[]>('/stats/severity-summary', 'GET', p),
      api<Risk[]>('/stats/high-risk-assets', 'GET', p),
      api<Rate>('/stats/ai-adoption-rate', 'GET', p),
    ])
    summary.value = s
    risks.value = r
    rate.value = a
  })
}
load()
</script>
<template>
  <div class="titlebar">
    <h1>统计报表</h1>
    <small>按工单创建时间统计，含起点、不含终点 · {{ zone }}</small>
  </div>
  <div class="stack">
    <form class="row tools" @submit.prevent="load">
      <input aria-label="开始时间" type="datetime-local" v-model="from" />至<input
        type="datetime-local"
        aria-label="结束时间"
        v-model="to"
      />
      <button class="primary" :disabled="busy">查询</button
      ><button
        class="minor"
        type="button"
        :disabled="busy"
        @click="reset"
      >
        全部时间
      </button>
    </form>
    <div class="metrics" v-if="rate">
      <div class="panel">
        <small>定级一致率</small>
        <h2>
          {{ rate.consistencyRate === null ? '无样本' : (rate.consistencyRate * 100).toFixed(2) + '%' }}
        </h2>
      </div>
      <div class="panel">
        <small>一致 / 已定级</small>
        <h2>{{ rate.matchedCount }} / {{ rate.triagedCount }}</h2>
      </div>
      <div class="panel">
        <small>评估次数</small>
        <h2>{{ rate.assessmentCount }}</h2>
      </div>
      <div class="panel">
        <small>平均评估耗时</small>
        <h2>{{ rate.avgLatencyMs === null ? '无样本' : rate.avgLatencyMs.toFixed(2) + ' ms' }}</h2>
      </div>
    </div>
    <div class="pair reports">
      <section class="panel stack">
        <h3>等级分布</h3>
        <div class="scroll">
          <table>
            <thead>
              <tr>
                <th>等级</th>
                <th>当前状态</th>
                <th>数量</th>
                <th>平均影响分</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="s in summary" :key="s.finalSeverity + s.status">
                <td>
                  <span :class="s.finalSeverity" class="tag">{{ s.finalSeverity }}</span>
                </td>
                <td>{{ states[s.status] }}</td>
                <td>{{ s.count }}</td>
                <td>{{ s.avgImpactScore?.toFixed(2) ?? '无样本' }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-if="!summary.length" class="empty">暂无已定级工单</p>
      </section>
      <section class="panel stack">
        <h3>高风险资产 · 前五名</h3>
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
              <tr v-for="a in risks" :key="a.assetId">
                <td>{{ a.assetName }}</td>
                <td>{{ a.incidentCount }}</td>
                <td>{{ a.resolvedSampleCount }}</td>
                <td>
                  {{
                    a.avgRecoverySeconds === null ? '无样本' : a.avgRecoverySeconds.toFixed(2) + ' 秒'
                  }}
                </td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-if="!risks.length" class="empty">暂无故障记录</p>
      </section>
    </div>
  </div>
</template>
