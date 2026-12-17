<script setup lang="ts">
import { ChevronLeft, ChevronRight } from 'lucide-vue-next'
defineOptions({ inheritAttrs: false })
defineProps<{ page: number; size: number; total: number; busy?: boolean }>()
defineEmits<{ change: [n: number] }>()
</script>
<template>
  <div class="row pager" v-if="total > size">
    <button
      type="button"
      aria-label="上一页"
      :disabled="busy || page <= 1"
      @click="$emit('change', page - 1)"
    >
      <ChevronLeft /></button
    ><span
      aria-live="polite"
      :style="{ minWidth: Math.ceil(total / size).toString().length * 2 + 4 + 'ch' }"
      >{{ page }} / {{ Math.ceil(total / size) }}</span
    >
    <button
      type="button"
      aria-label="下一页"
      :disabled="busy || page * size >= total"
      @click="$emit('change', page + 1)"
    >
      <ChevronRight />
    </button>
  </div>
</template>
