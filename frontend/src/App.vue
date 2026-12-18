<script setup lang="ts">
import { computed, ref, watch, nextTick } from 'vue'
import { useRoute } from 'vue-router'
import { Inbox, Box, Layers, Users, ChartColumn, X } from 'lucide-vue-next'
import { useSession, notice, failed, dismissNotice } from './api'
import { roles } from './domain'
import BrandMark from './BrandMark.vue'

const session = useSession(),
  route = useRoute()
const toastEl = ref<HTMLElement>()
const desk = computed(() => route.path.startsWith('/incidents') && route.path !== '/incidents/new')
const initial = computed(() => [...(session.user?.realName || '')][0] || '?')
const nav = computed(() => [
  { to: '/incidents', icon: Inbox, label: '工单工作台' },
  { to: '/assets', icon: Box, label: '资产目录' },
  { to: '/severity-rules', icon: Layers, label: '分级规则' },
  ...(session.role === 'ADMIN'
    ? [
        { to: '/users', icon: Users, label: '用户管理' },
        { to: '/stats', icon: ChartColumn, label: '统计报表' },
      ]
    : []),
])

watch(notice, async (val) => {
  await nextTick()
  const el = toastEl.value as
    (HTMLElement & { showPopover?: () => void; hidePopover?: () => void }) | undefined
  if (!el) return
  try {
    if (val) {
      if (el.matches(':popover-open')) el.hidePopover?.()
      el.showPopover?.()
    } else if (el.matches(':popover-open')) {
      el.hidePopover?.()
    }
  } catch {
    // 浏览器不支持 popover API 时自动回退到普通 fixed 定位
  }
})
</script>
<template>
  <div>
    <header v-if="session.user">
      <div class="wrap row between">
        <RouterLink class="brand" to="/incidents" aria-label="事件分诊中心">
          <BrandMark :size="32" />
          <span class="brand-text">
            <strong>事件分诊中心</strong>
            <small>TRIAGE HUB</small>
          </span>
        </RouterLink>
        <nav aria-label="主导航">
          <RouterLink
            v-for="n in nav"
            :key="n.to"
            :to="n.to"
            :class="{
              current: n.to === '/incidents' ? route.path.startsWith(n.to) : route.path === n.to,
            }"
            ><component :is="n.icon" />{{ n.label }}</RouterLink
          >
        </nav>
        <div class="row">
          <RouterLink
            to="/profile"
            class="avatar"
            aria-label="个人中心"
            :title="session.user.realName + ' · ' + roles[session.user.role]"
            >{{ initial }}</RouterLink
          >
        </div>
      </div>
    </header>
    <main class="wrap"><RouterView :key="desk ? 'desk' : route.path" /></main>
    <div
      ref="toastEl"
      popover="manual"
      v-show="notice"
      class="toast"
      :class="{ error: failed }"
      role="status"
      :aria-live="failed ? 'assertive' : 'polite'"
      @click="dismissNotice"
    >
      <span>{{ notice }}</span>
      <X class="toast-close" aria-hidden="true" />
    </div>
  </div>
</template>
