<script setup lang="ts">
import { ChevronLeft, ChevronRight } from 'lucide-vue-next'
defineProps<{ page: number; size: number; total: number }>()
defineEmits<{ change: [n: number] }>()
</script>
<template>
  <div class="row pager" v-if="total > size">
    <button aria-label="上一页" :disabled="page <= 1" @click="$emit('change', page - 1)">
      <ChevronLeft /></button
    >{{ page }} / {{ Math.ceil(total / size)
    }}<button aria-label="下一页" :disabled="page * size >= total" @click="$emit('change', page + 1)">
      <ChevronRight />
    </button>
  </div>
</template>
