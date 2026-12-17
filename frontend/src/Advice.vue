<script setup lang="ts">
import { Sparkles } from 'lucide-vue-next'
import type { Suggestion } from './domain'
defineProps<{ value: Suggestion }>()
</script>
<template>
  <section class="advice stack">
    <div class="row between">
      <strong class="row"
        ><Sparkles />评估建议
        <span class="tag" :class="value.suggestedSeverity">{{ value.suggestedSeverity }}</span></strong
      ><b class="score">{{ value.impactScore }} <small>/ 100</small></b>
    </div>
    <p><b>影响范围</b>　{{ value.affectedScope }}</p>
    <p><b>根因推测</b>　{{ value.rootCauseGuess }}</p>
    <p><b>处置建议</b>　{{ value.mitigationSteps }}</p>
    <small
      >{{ value.engineType === 'LLM_API' ? 'AI · ' + value.modelName : '本地规则' }} ·
      {{ value.latencyMs }} ms · 仅供参考</small
    >
  </section>
</template>
