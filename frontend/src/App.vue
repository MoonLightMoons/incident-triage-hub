<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import { Inbox, Box, Layers, Users, ChartColumn, LayoutGrid, Scan } from 'lucide-vue-next'
import { useSession, notice, failed } from './api'
import { roles } from './domain'
const session = useSession(),
  route = useRoute()
const desk = computed(() => route.path.startsWith('/incidents') && route.path !== '/incidents/new')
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
</script>
<template>
  <div :class="{ focus: session.focus && desk }">
    <header v-if="session.user">
      <div class="wrap row between">
        <RouterLink class="brand" to="/incidents"><img src="/mark.svg" alt="" />Triage Hub</RouterLink>
        <nav>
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
          <div v-if="desk" class="switch row">
            <button :aria-pressed="!session.focus" @click="session.layout(false)">
              <LayoutGrid />全景</button
            ><button :aria-pressed="session.focus" @click="session.layout(true)"><Scan />专注</button>
          </div>
          <RouterLink
            to="/profile"
            class="avatar"
            aria-label="个人中心"
            :title="session.user.realName + ' · ' + roles[session.user.role]"
            >{{ session.user.realName.slice(0,1) }}</RouterLink
          >
        </div>
      </div>
    </header>
    <main class="wrap"><RouterView :key="desk ? 'desk' : route.path" /></main>
    <button v-if="notice" class="toast" :class="{ error: failed }" role="status" @click="notice = ''">
      {{ notice }}
    </button>
  </div>
</template>
