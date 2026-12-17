<script setup lang="ts">
import {
  Archive,
  Ban,
  CircleCheck,
  ClipboardCheck,
  Clock3,
  ScanEye,
  Undo2,
  Wrench,
} from 'lucide-vue-next'
import { states, type State } from './domain'

defineProps<{ state: State }>()
const icons = {
  PENDING_TRIAGE: Clock3,
  TRIAGED: ClipboardCheck,
  IN_PROGRESS: Wrench,
  PENDING_VERIFY: ScanEye,
  RESOLVED: CircleCheck,
  CLOSED: Archive,
  CANCELLED: Undo2,
  REJECTED: Ban,
}
</script>

<template>
  <span class="status" :class="state">
    <component :is="icons[state]" aria-hidden="true" />{{ states[state] }}
  </span>
</template>

<style scoped>
.status {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  white-space: nowrap;
  flex: none;
  padding: 3px 8px;
  border-radius: 7px;
  font-size: 12px;
  line-height: 18px;
  font-weight: 600;
  color: #53677a;
  background: #eef2f6;
  vertical-align: middle;
}
.status svg {
  width: 14px;
  height: 14px;
  stroke-width: 2.15;
}
.PENDING_TRIAGE {
  color: #995006;
  background: #fff2d8;
}
.TRIAGED {
  color: #2554b0;
  background: #e9efff;
}
.IN_PROGRESS {
  color: #036397;
  background: #dcf1ff;
}
.PENDING_VERIFY {
  color: #04726b;
  background: #d9f6f1;
}
.RESOLVED {
  color: #137243;
  background: #e0f6e9;
}
.CLOSED {
  color: #3c6075;
  background: #e7f0f4;
}
.REJECTED {
  color: #b42b39;
  background: #ffe9ec;
}
</style>
