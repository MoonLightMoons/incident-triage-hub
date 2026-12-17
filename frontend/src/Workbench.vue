<script setup lang="ts">
import { ref, reactive, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ChevronLeft, ChevronRight, SlidersHorizontal, Search, Plus, RefreshCw } from 'lucide-vue-next'
import { useSession, api, tell } from './api'
import { levels, states, date, zone, windowParams, type Ticket, type Page } from './domain'
import Pager from './Pager.vue'
import TicketDetail from './TicketDetail.vue'
const router = useRouter(),
  route = useRoute(),
  session = useSession()
const filters = reactive({
  title: '',
  status: '',
  incidentNo: '',
  finalSeverity: '',
  assetId: '',
  from: '',
  to: '',
})
const result = ref<Page<Ticket>>(),
  filterOpen = ref(false),
  loading = ref(false),
  revision = ref(0)
const selected = computed(() => Number(route.params.id) || result.value?.items[0]?.id)
const position = computed(() => result.value?.items.findIndex((x) => x.id === selected.value) ?? -1)
const title = computed(() =>
  session.role === 'REPORTER' ? '我的上报' : session.role === 'ADMIN' ? '全部工单' : '工单分诊',
)
let generation = 0
async function load(page = 1, reset = false, tail = false) {
  const request = ++generation
  loading.value = true
  try {
    const { from, to, ...fields } = filters
    const query = Object.fromEntries(Object.entries(fields).filter(([, v]) => v !== ''))
    const rows = await api<Page<Ticket>>('/incidents', 'GET', {
      ...query,
      ...windowParams(from, to),
      page,
      size: 10,
    })
    if (request !== generation) return
    result.value = rows
    if (reset)
      await router.replace(
        tail && rows.items.length ? '/incidents/' + rows.items.at(-1)?.id : '/incidents',
      )
    revision.value++
  } catch (e) {
    if (request === generation) tell((e as Error).message, true)
  } finally {
    if (request === generation) loading.value = false
  }
}
function clear() {
  Object.assign(filters, {
    title: '',
    status: '',
    incidentNo: '',
    finalSeverity: '',
    assetId: '',
    from: '',
    to: '',
  })
  load(1, true)
}
function select(id: number) {
  router.replace('/incidents/' + id)
}
function move(delta: number) {
  const page = result.value
  if (!page || loading.value) return
  const target = page.items[position.value + delta]
  if (target) select(target.id)
  else if ((delta > 0 && page.page * page.size < page.total) || (delta < 0 && page.page > 1))
    load(page.page + delta, true, delta < 0)
}
function key(e: KeyboardEvent) {
  if (
    e.altKey ||
    e.ctrlKey ||
    e.metaKey ||
    document.querySelector('dialog[open]') ||
    (e.target as HTMLElement)?.closest('input,textarea,select')
  )
    return
  const keys = session.focus ? ['ArrowLeft', 'ArrowRight'] : ['ArrowUp', 'ArrowDown']
  if (keys.includes(e.key)) {
    e.preventDefault()
    move(e.key === keys[0] ? -1 : 1)
  }
}
function updated() {
  if (selected.value) select(selected.value)
  load(result.value?.page)
}
watch(
  () => route.params.id,
  () => {
    if (!route.params.id && route.path === '/incidents' && !loading.value) clear()
  },
)
onMounted(() => {
  load()
  window.addEventListener('keydown', key)
})
onUnmounted(() => window.removeEventListener('keydown', key))
</script>
<template>
  <div class="desk">
    <div class="titlebar row between">
      <div>
        <h1>{{ title }}</h1>
        <small>{{ result?.total ?? '—' }} 件工单 · {{ zone }}</small>
      </div>
      <div class="row">
        <button class="minor" @click="load(result?.page)" :disabled="loading" title="刷新">
          <RefreshCw />刷新
        </button>
        <RouterLink v-if="session.role === 'REPORTER'" class="primary" to="/incidents/new"
          ><Plus />上报事件</RouterLink
        >
      </div>
    </div>
    <div class="stage">
      <section class="queue stack">
        <form @submit.prevent="load(1, true)" class="stack">
          <div class="row">
            <div class="search row">
              <Search /><input
                type="search"
                v-model.trim="filters.title"
                placeholder="搜索工单标题"
                aria-label="搜索工单标题"
                @search="load(1, true)"
              />
            </div>
            <button
              type="button"
              class="minor"
              @click="filterOpen = !filterOpen"
              :aria-pressed="filterOpen"
            >
              <SlidersHorizontal />筛选
            </button>
          </div>
          <div v-if="filterOpen" class="stack filters">
            <div class="pair">
              <label>单号<input v-model.trim="filters.incidentNo" /></label
              ><label>资产 ID<input v-model="filters.assetId" type="number" min="1" /></label>
            </div>
            <label
              >最终等级<select v-model="filters.finalSeverity">
                <option value="">全部等级</option>
                <option v-for="l in levels" :key="l">{{ l }}</option>
              </select></label
            >
            <label>创建时间起点<input type="datetime-local" v-model="filters.from" /></label
            ><label>创建时间终点<input type="datetime-local" v-model="filters.to" /></label>
            <div class="row">
              <button type="button" class="minor" @click="clear">重置</button
              ><button class="primary">应用筛选</button>
            </div>
          </div>
          <div class="row between">
            <select
              aria-label="状态筛选"
              class="compact"
              v-model="filters.status"
              @change="load(1, true)"
            >
              <option value="">全部状态</option>
              <option v-for="(name, status) in states" :key="status" :value="status">
                {{ name }}
              </option></select
            ><small>{{ loading ? '加载中…' : (result?.total ?? 0) + ' 件' }}</small>
          </div>
        </form>
        <div class="tickets">
          <button
            v-for="item in result?.items"
            :key="item.id"
            class="ticket"
            :aria-pressed="item.id === selected"
            @click="select(item.id)"
          >
            <span
              class="tag"
              :title="item.finalSeverity ? '最终等级' : '建议等级'"
              :class="item.finalSeverity || item.aiSeverity"
              >{{ item.finalSeverity || item.aiSeverity || '—' }}</span
            >
            <span class="clip"
              ><strong>{{ item.title }}</strong
              ><small>{{ item.incidentNo }} · {{ date(item.createdAt).slice(5) }}</small></span
            ><small>{{ states[item.status] }}</small>
          </button>
          <p v-if="!loading && !result?.items.length" class="empty">没有匹配的工单</p>
        </div>
        <Pager v-if="result" v-bind="result" @change="load($event, true)" />
      </section>
      <div class="focushead row between">
        <button class="minor" @click="session.layout(false)">返回列表</button>
        <div class="row">
          <button
            aria-label="上一件"
            class="minor"
            :disabled="position <= 0 && result?.page === 1"
            @click="move(-1)"
          >
            <ChevronLeft /></button
          >{{ position < 0 ? '单件' : (result!.page - 1) * 10 + position + 1 + ' / ' + result!.total
          }}<button
            aria-label="下一件"
            class="minor"
            :disabled="!!result && (result.page - 1) * 10 + position + 1 >= result.total"
            @click="move(1)"
          >
            <ChevronRight />
          </button>
        </div>
      </div>
      <TicketDetail v-if="selected" :key="selected + '-' + revision" :id="selected" @updated="updated" />
      <div v-else class="empty">{{ loading ? '正在读取工单…' : '暂无可显示的工单' }}</div>
    </div>
  </div>
</template>
