<script setup lang="ts">
import { computed } from 'vue'
import { Sparkles, Compass, Radar, GitBranch, ShieldCheck } from 'lucide-vue-next'
import type { Suggestion } from './domain'
import { renderMarkdown } from './markdown'

const props = defineProps<{ value: Suggestion }>()

const radius = 35
const circumference = 2 * Math.PI * radius
const clampedScore = computed(() => Math.max(0, Math.min(100, props.value.impactScore)))
const dashOffset = computed(() => circumference * (1 - clampedScore.value / 100))
const strokeColor = computed(() => {
  const s = props.value.suggestedSeverity
  if (s === 'P0') return '#dc2626'
  if (s === 'P1') return '#d97706'
  if (s === 'P2') return '#0369a1'
  return '#64748b'
})
const isLlm = computed(() => props.value.engineType === 'LLM_API')
</script>
<template>
  <section class="advice stack">
    <div class="row between" style="flex-wrap: wrap">
      <div class="row" style="flex-wrap: wrap">
        <span class="engine-pill" :class="isLlm ? 'llm' : 'rule'">
          <Sparkles v-if="isLlm" />
          <Compass v-else />
          {{ isLlm ? 'AI · ' + (value.modelName || 'LLM') : '本地规则引擎' }}
        </span>
        <small class="mono">{{ value.latencyMs }} ms</small>
        <small>· 仅供参考</small>
      </div>
      <span class="tag" :class="value.suggestedSeverity">建议 {{ value.suggestedSeverity }}</span>
    </div>

    <div class="advice-body">
      <div class="dial-wrap">
        <div class="dial" :aria-label="`影响评分 ${value.impactScore} / 100`">
          <svg viewBox="0 0 88 88" aria-hidden="true">
            <circle
              cx="44"
              cy="44"
              :r="radius + 5"
              fill="none"
              stroke="#cde2f0"
              stroke-width="1"
              stroke-dasharray="2 4"
            />
            <circle
              cx="44"
              cy="44"
              :r="radius"
              fill="none"
              stroke="#dbeaf4"
              stroke-width="6.5"
            />
            <circle
              cx="44"
              cy="44"
              :r="radius"
              fill="none"
              :stroke="strokeColor"
              stroke-width="6.5"
              stroke-linecap="round"
              :stroke-dasharray="circumference"
              :stroke-dashoffset="dashOffset"
            />
          </svg>
          <div class="dial-center">
            <strong>{{ value.impactScore }}</strong>
            <small>/ 100</small>
          </div>
        </div>
        <small>影响评分</small>
      </div>

      <div class="advice-items">
        <div class="advice-row">
          <b><Radar />影响范围</b>
          <div class="md-body compact-md" v-html="renderMarkdown(value.affectedScope)"></div>
        </div>
        <div class="advice-row">
          <b><GitBranch />根因推测</b>
          <div class="md-body compact-md" v-html="renderMarkdown(value.rootCauseGuess)"></div>
        </div>
        <div class="advice-row">
          <b><ShieldCheck />处置建议</b>
          <div class="md-body compact-md" v-html="renderMarkdown(value.mitigationSteps)"></div>
        </div>
      </div>
    </div>
  </section>
</template>
