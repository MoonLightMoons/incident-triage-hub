<script setup lang="ts">
import { ref, reactive, computed, onMounted, onUnmounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { SlidersHorizontal, Search, Plus, RefreshCw, X, RotateCcw } from 'lucide-vue-next'
import { useSession, api, tell, loadAllAssets } from './api'
import {
  levels,
  states,
  date,
  zone,
  windowParams,
  type State,
  type Asset,
  type Ticket,
  type Page,
} from './domain'
import UiSelect from './UiSelect.vue'
import StatusBadge from './StatusBadge.vue'
import Pager from './Pager.vue'
import TicketDetail from './TicketDetail.vue'

const router = useRouter(),
  route = useRoute(),
  session = useSession()

const defaults = { incidentNo: '', assetId: '', finalSeverity: '', from: '', to: '' }
const filters = reactive({ title: '', status: '', ...defaults })
const draft = reactive({ ...defaults })
const advancedCount = computed(
  () =>
    [filters.incidentNo, filters.assetId, filters.finalSeverity, filters.from || filters.to].filter(
      Boolean,
    ).length,
)
const statusOptions = [
  { label: '全部状态', value: '' },
  ...(Object.keys(states) as State[]).map((state) => ({ label: states[state], value: state, state })),
]
const levelOptions = [
  { label: '全部等级', value: '' },
  ...levels.map((value) => ({ label: value, value })),
]
const assetOptions = computed(() => [
  { label: '全部资产', value: '' },
  ...assets.value.map((a) => ({ label: a.assetName + ' · ' + a.assetCode, value: String(a.id) })),
])

const result = ref<Page<Ticket>>(),
  assets = ref<Asset[]>([]),
  assetsLoaded = ref(false),
  filterDialog = ref<HTMLDialogElement>(),
  filterError = ref(''),
  tickets = ref<HTMLElement>(),
  loading = ref(false),
  revision = ref(0)

const selected = computed(() => Number(route.params.id) || result.value?.items[0]?.id)
const position = computed(() => result.value?.items.findIndex((x) => x.id === selected.value) ?? -1)
const title = computed(() =>
  session.role === 'REPORTER' ? '我的上报' : session.role === 'ADMIN' ? '全部工单' : '工单分诊',
)

async function ensureAssets() {
  if (assetsLoaded.value) return
  try {
    assets.value = await loadAllAssets()
    assetsLoaded.value = true
  } catch (e) {
    filterError.value = (e as Error).message
  }
}

function openFilters() {
  filterError.value = ''
  const { title, status, ...advanced } = filters
  Object.assign(draft, advanced)
  filterDialog.value?.showModal()
  ensureAssets()
}

function applyFilters() {
  try {
    windowParams(draft.from, draft.to)
  } catch (e) {
    filterError.value = (e as Error).message
    return
  }
  Object.assign(filters, draft)
  filterDialog.value?.close()
  load(1, true)
}

watch(
  selected,
  () => {
    tickets.value
      ?.querySelector('[aria-current]')
      ?.scrollIntoView({ block: 'nearest', inline: 'nearest' })
  },
  { flush: 'post' },
)

let generation = 0
async function load(page = 1, reset = false, tail = false, bumpRevision = true) {
  const request = ++generation
  loading.value = true
  try {
    const { from, to, ...fields } = filters
    const query = Object.fromEntries(Object.entries(fields).filter(([, v]) => String(v).trim() !== ''))
    const rows = await api<Page<Ticket>>('/incidents', 'GET', {
      ...query,
      ...windowParams(from, to),
      page,
      size: 10,
    })
    if (request !== generation) return
    const previous = selected.value
    result.value = rows
    if (reset) tickets.value?.scrollTo(0, 0)
    if (reset)
      await router.replace(
        tail && rows.items.length ? '/incidents/' + rows.items.at(-1)?.id : '/incidents',
      )
    if (bumpRevision && previous === selected.value) revision.value++
  } catch (e) {
    if (request === generation) tell((e as Error).message, true)
  } finally {
    if (request === generation) loading.value = false
  }
}

function select(id: number) {
  if (Number(route.params.id) === id) return
  router.replace('/incidents/' + id)
}

function move(delta: number) {
  const page = result.value
  if (!page || loading.value || position.value < 0) return
  const target = page.items[position.value + delta]
  if (target) select(target.id)
  else if ((delta > 0 && page.page * page.size < page.total) || (delta < 0 && page.page > 1))
    load(page.page + delta, true, delta < 0, false)
}

function key(e: KeyboardEvent) {
  if (
    e.altKey ||
    e.ctrlKey ||
    e.metaKey ||
    document.querySelector('dialog[open]') ||
    (e.target as HTMLElement)?.closest('input,textarea,[role="combobox"]')
  )
    return
  if (e.key === 'ArrowUp' || e.key === 'ArrowDown') {
    e.preventDefault()
    move(e.key === 'ArrowUp' ? -1 : 1)
  }
}

function updated() {
  if (selected.value) select(selected.value)
  load(result.value?.page || 1, false, false, true)
}

onMounted(() => {
  load(1, false, false, false)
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
        <button
          type="button"
          class="minor"
          @click="load(result?.page || 1)"
          :disabled="loading"
          title="刷新工单列表与当前详情"
        >
          <RefreshCw :class="{ spinning: loading }" />刷新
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
                @search="!filters.title && load(1, true)"
              />
            </div>
            <button
              type="button"
              class="minor filter-trigger"
              :class="{ applied: advancedCount }"
              aria-haspopup="dialog"
              @click="openFilters"
            >
              <SlidersHorizontal />筛选<span v-if="advancedCount">{{ advancedCount }}</span>
            </button>
          </div>
          <div class="row between">
            <UiSelect
              label="状态筛选"
              class="compact"
              v-model="filters.status"
              :options="statusOptions"
              @change="load(1, true)"
            />
            <small>{{ loading ? '加载中…' : (result?.total ?? 0) + ' 件' }}</small>
          </div>
        </form>
        <dialog
          ref="filterDialog"
          class="filter-dialog"
          aria-labelledby="filter-heading"
          @click.self="filterDialog?.close()"
        >
          <form class="stack" @submit.prevent="applyFilters">
            <div class="row between">
              <h3 id="filter-heading" class="row"><SlidersHorizontal />筛选工单</h3>
              <button type="button" aria-label="关闭筛选" @click="filterDialog?.close()"><X /></button>
            </div>
            <div v-if="filterError" class="alert" role="alert">{{ filterError }}</div>
            <div class="pair">
              <label
                >工单编号<input autofocus v-model.trim="draft.incidentNo" placeholder="输入完整单号"
              /></label>
              <label
                >最终等级<UiSelect
                  label="最终等级"
                  v-model="draft.finalSeverity"
                  :options="levelOptions"
              /></label>
            </div>
            <label
              >关联资产<UiSelect label="关联资产" v-model="draft.assetId" :options="assetOptions"
            /></label>
            <div class="pair">
              <label>创建时间起点<input type="datetime-local" v-model="draft.from" /></label>
              <label>创建时间终点<input type="datetime-local" v-model="draft.to" /></label>
            </div>
            <div class="row between">
              <button type="button" class="link" @click="Object.assign(draft, defaults)">
                <RotateCcw />重置
              </button>
              <div class="row">
                <button type="button" class="minor" @click="filterDialog?.close()">取消</button>
                <button class="primary" :disabled="loading">应用筛选</button>
              </div>
            </div>
          </form>
        </dialog>
        <div ref="tickets" class="tickets" :aria-busy="loading">
          <button
            v-for="(item, index) in result?.items"
            :style="{ '--index': index }"
            :key="item.id"
            type="button"
            class="ticket"
            :class="'rail-' + (item.finalSeverity || item.aiSeverity || 'none')"
            :aria-current="item.id === selected ? 'true' : undefined"
            @click="select(item.id)"
          >
            <span
              class="tag"
              :title="item.finalSeverity ? '最终等级' : '建议等级'"
              :class="item.finalSeverity || item.aiSeverity"
              >{{ item.finalSeverity || item.aiSeverity || '—' }}</span
            >
            <span class="clip"
              ><strong :title="item.title">{{ item.title }}</strong
              ><small class="mono">{{ item.incidentNo }} · {{ date(item.createdAt).slice(5) }}</small></span
            ><StatusBadge :state="item.status" />
          </button>
          <p v-if="!loading && !result?.items.length" class="empty">没有匹配的工单</p>
        </div>
        <Pager
          v-if="result"
          :busy="loading"
          v-bind="result"
          @change="load($event, true, false, false)"
        />
      </section>
      <TicketDetail v-if="selected" :id="selected" :refresh-token="revision" @updated="updated" />
      <div v-else class="empty">{{ loading ? '正在读取工单…' : '暂无可显示的工单' }}</div>
    </div>
  </div>
</template>
