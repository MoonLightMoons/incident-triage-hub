<script setup lang="ts" generic="T extends string | number | boolean">
import { computed, onBeforeUnmount, ref, useId } from 'vue'
import { Check, ChevronDown } from 'lucide-vue-next'
import type { State } from './domain'
import StatusBadge from './StatusBadge.vue'

const props = defineProps<{
  label: string
  modelValue?: T
  options: { value: T; label: string; state?: State }[]
  placeholder?: string
  disabled?: boolean
}>()
const emit = defineEmits<{ 'update:modelValue': [value: T]; change: [value: T] }>()
const id = useId()
const trigger = ref<HTMLButtonElement>()
const list = ref<HTMLElement>()
const open = ref(false)
const active = ref(0)
const current = computed(() => props.options.findIndex((o) => o.value === props.modelValue))
const choice = computed(() => props.options[current.value])

// 原生浮层在 dialog 之上展示，也不会被表格或队列的滚动容器裁掉。
function position() {
  const rect = trigger.value!.getBoundingClientRect()
  const width = Math.min(Math.max(rect.width, 172), innerWidth - 20)
  const below = innerHeight - rect.bottom
  const above = rect.top
  const flip = below < Math.min(340, props.options.length * 42 + 24) && above > below
  Object.assign(list.value!.style, {
    width: width + 'px',
    left: Math.max(10, Math.min(rect.left, innerWidth - width - 10)) + 'px',
    top: flip ? 'auto' : rect.bottom + 6 + 'px',
    bottom: flip ? innerHeight - rect.top + 6 + 'px' : 'auto',
    maxHeight: Math.min(330, (flip ? above : below) - 16) + 'px',
    transformOrigin: flip ? 'bottom' : 'top',
  })
}

function close() {
  if (open.value) list.value?.hidePopover()
}
function onScroll(event: Event) {
  // 只响应触发器所在容器的滚动，翻页刷新详情不应关闭队列里的菜单。
  if (event.target instanceof Node && event.target.contains(trigger.value!)) close()
}
function cleanup() {
  window.removeEventListener('resize', close)
  window.removeEventListener('scroll', onScroll, true)
}
onBeforeUnmount(cleanup)

function beforeToggle(event: Event) {
  open.value = (event as ToggleEvent).newState === 'open'
  if (!open.value) return cleanup()
  position()
  active.value = Math.max(0, current.value)
  window.addEventListener('resize', close)
  window.addEventListener('scroll', onScroll, true)
}
function reveal() {
  const menu = list.value
  const option = menu?.children[active.value] as HTMLElement | undefined
  if (!open.value || !menu || !option) return
  const bottom = option.offsetTop + option.offsetHeight
  if (option.offsetTop < menu.scrollTop) menu.scrollTop = option.offsetTop
  else if (bottom > menu.scrollTop + menu.clientHeight) menu.scrollTop = bottom - menu.clientHeight
}
function choose(index: number) {
  const option = props.options[index]
  close()
  if (option && option.value !== props.modelValue) {
    emit('update:modelValue', option.value)
    emit('change', option.value)
  }
}
let prefix = ''
let lastKey = 0
function key(event: KeyboardEvent) {
  const k = event.key
  if (event.ctrlKey || event.metaKey || event.altKey) return
  if (k === 'Tab') return close()
  if (open.value && ['Enter', ' ', 'Escape'].includes(k)) {
    event.preventDefault()
    return k === 'Escape' ? close() : choose(active.value)
  }
  const text = k.length === 1 && k !== ' '
  if (!text && !['ArrowDown', 'ArrowUp', 'Home', 'End'].includes(k)) return
  event.preventDefault()
  const wasOpen = open.value
  if (!wasOpen) list.value?.showPopover()
  const end = props.options.length - 1
  if (text) {
    prefix = (event.timeStamp - lastKey > 700 ? '' : prefix) + k.toLowerCase()
    lastKey = event.timeStamp
    const found = props.options.findIndex((o) => o.label.toLowerCase().includes(prefix))
    if (found !== -1) active.value = found
  } else if (k === 'Home') active.value = 0
  else if (k === 'End') active.value = end
  else if (wasOpen) active.value = Math.max(0, Math.min(end, active.value + (k === 'ArrowUp' ? -1 : 1)))
  reveal()
}
</script>

<template>
  <span class="picker">
    <button
      ref="trigger"
      type="button"
      role="combobox"
      class="pick"
      :aria-label="label"
      :aria-controls="id"
      :aria-expanded="open"
      :aria-activedescendant="open ? id + '-' + active : undefined"
      :popovertarget="id"
      :disabled="disabled || !options.length"
      @keydown.stop="key"
    >
      <StatusBadge v-if="choice?.state" :state="choice.state" />
      <span v-else class="value" :class="{ placeholder: !choice }">{{
        choice?.label ?? placeholder
      }}</span>
      <ChevronDown aria-hidden="true" />
    </button>
    <span
      :id="id"
      ref="list"
      class="menu"
      popover="auto"
      role="listbox"
      :aria-label="label"
      @beforetoggle="beforeToggle"
      @toggle="reveal"
      @mousedown.prevent
      @click.prevent
    >
      <span
        v-for="(option, i) in options"
        :id="id + '-' + i"
        :key="String(option.value)"
        role="option"
        :aria-selected="current === i"
        :class="{ active: active === i }"
        @pointermove="active = i"
        @click="choose(i)"
      >
        <StatusBadge v-if="option.state" :state="option.state" />
        <span v-else>{{ option.label }}</span>
        <Check v-if="current === i" aria-hidden="true" />
      </span>
    </span>
  </span>
</template>

<style scoped>
.picker {
  display: block;
  min-width: 0;
}
.pick {
  width: 100%;
  min-height: 41px;
  justify-content: space-between;
  font-size: 14px;
  color: var(--ink);
  padding: 7px 11px;
  border-radius: 9px;
  border: 1px solid #d4e0e8;
  background: white;
  text-align: left;
  transition:
    border-color 0.18s,
    box-shadow 0.18s,
    background-color 0.18s;
}
.pick:hover:enabled {
  border-color: #86bedb;
}
.pick[aria-expanded='true'] {
  border-color: #59a8d2;
  box-shadow: 0 0 0 3px #e8f5fc;
}
.pick > svg {
  color: var(--muted);
  width: 16px;
  transition: transform 0.22s;
}
.pick[aria-expanded='true'] > svg {
  transform: rotate(-180deg);
  color: var(--sea);
}
.value {
  overflow: hidden;
  text-overflow: ellipsis;
}
.placeholder {
  color: var(--muted);
}
.menu {
  position: fixed;
  inset: auto;
  margin: 0;
  padding: 5px;
  background: white;
  color: var(--ink);
  font-size: 14px;
  line-height: 1.45;
  border: 1px solid var(--line);
  box-shadow:
    0 12px 34px #133e5a21,
    0 2px 6px #133e5a09;
  border-radius: 13px;
  overflow-y: auto;
  scrollbar-width: thin;
  overscroll-behavior: contain;
}
.menu:popover-open {
  animation: unfold 0.19s cubic-bezier(0.2, 0.8, 0.2, 1);
}
.menu [role='option'] {
  min-height: 40px;
  padding: 7px 10px;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  white-space: normal;
  overflow-wrap: anywhere;
  cursor: pointer;
  transition: background-color 0.12s;
}
.menu [aria-selected='true'] {
  color: var(--sea);
  font-weight: 600;
}
.menu .active {
  background: var(--tint);
}
.menu svg {
  width: 16px;
  stroke-width: 2.4;
}
@keyframes unfold {
  from {
    opacity: 0;
    transform: scale(0.97, 0.9);
  }
}
</style>
