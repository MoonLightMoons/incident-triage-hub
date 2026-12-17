<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRoute } from 'vue-router'
import { Plus, Search, X } from 'lucide-vue-next'
import { api, useTask, useSession, tell } from './api'
import { roles, type Asset, type Person, type Page, type Role } from './domain'
import UiSelect from './UiSelect.vue'
import Pager from './Pager.vue'

const roleOptions = Object.entries(roles).map(([value, label]) => ({ value, label }))
const statusOptions = [
  { label: '启用', value: 1 },
  { label: '停用', value: 0 },
]
const scroll = ref<HTMLElement>()
const route = useRoute(),
  session = useSession()
const users = computed(() => route.path === '/users'),
  admin = computed(() => session.role === 'ADMIN')

const search = ref(''),
  status = ref(''),
  category = ref(''),
  role = ref('')
const list = ref<Page<Asset> | Page<Person>>(),
  modal = ref<HTMLDialogElement>(),
  confirmModal = ref<HTMLDialogElement>(),
  modalError = ref(''),
  confirmError = ref('')
const asset = ref<Partial<Asset>>(),
  pendingChange = ref<{ user: Person; kind: 'role' | 'status'; value: string | number; text: string }>()
const { busy, run } = useTask()

const hasFilters = computed(() => Boolean(search.value || status.value || category.value || role.value))

async function load(page = 1) {
  const params = { status: status.value || undefined, page, size: 12 }
  list.value = users.value
    ? await api<Page<Person>>('/users', 'GET', {
        ...params,
        username: search.value || undefined,
        role: role.value || undefined,
      })
    : await api<Page<Asset>>('/assets', 'GET', {
        ...params,
        keyword: search.value || undefined,
        category: category.value || undefined,
      })
  scroll.value?.scrollTo({ top: 0 })
}

run(() => load())

function resetFilters() {
  search.value = ''
  status.value = ''
  category.value = ''
  role.value = ''
  run(() => load(1))
}

function edit(id?: number) {
  modalError.value = ''
  run(async () => {
    asset.value = id
      ? await api<Asset>('/assets/' + id)
      : { criticality: 3, slaResponseMin: 30, status: 1 }
    modal.value?.showModal()
  })
}

function save() {
  modalError.value = ''
  run(
    async () => {
      const current = asset.value!
      const payload: Record<string, unknown> = {
        assetName: current.assetName,
        category: current.category,
        criticality: Number(current.criticality),
        slaResponseMin: Number(current.slaResponseMin),
        ownerName: current.ownerName ?? '',
        status: Number(current.status),
      }
      if (!current.id) payload.assetCode = current.assetCode
      await api(current.id ? '/assets/' + current.id : '/assets', current.id ? 'PUT' : 'POST', payload)
      modal.value?.close()
      tell('资产已保存')
      await load(current.id ? list.value?.page : 1)
    },
    {
      onError(e) {
        modalError.value = e instanceof Error ? e.message : '保存失败'
      },
    },
  )
}

function askChange(user: Person, kind: 'role' | 'status', value: string | number) {
  const text = kind === 'role' ? '改为' + roles[value as Role] : value ? '启用' : '停用'
  confirmError.value = ''
  pendingChange.value = { user, kind, value, text }
  confirmModal.value?.showModal()
}

function confirmApply() {
  const target = pendingChange.value
  if (!target) return
  confirmError.value = ''
  run(
    async () => {
      await api('/users/' + target.user.id + '/' + target.kind, 'PUT', {
        [target.kind]: target.value,
      })
      confirmModal.value?.close()
      tell('账号已更新')
      await load(list.value?.page)
    },
    {
      onError(e) {
        confirmError.value = e instanceof Error ? e.message : '账号更新失败'
      },
    },
  )
}
</script>
<template>
  <div class="titlebar row between">
    <div>
      <span class="eyebrow">{{ users ? 'USER ACCESS' : 'ASSET REGISTRY' }}</span>
      <h1>{{ users ? '用户管理' : '资产目录' }}</h1>
    </div>
    <button type="button" class="primary" v-if="!users && admin" @click="edit()">
      <Plus />新增资产
    </button>
  </div>
  <div class="panel stack catalog" :class="{ paged: list && list.total > list.size }">
    <form class="row tools" @submit.prevent="run(() => load(1))">
      <input v-model.trim="search" :placeholder="users ? '搜索用户名' : '搜索名称或资产编码'" />
      <UiSelect
        v-if="users"
        v-model="role"
        label="角色筛选"
        :disabled="busy"
        :options="[{ value: '', label: '全部角色' }, ...roleOptions]"
        @change="run(() => load(1))"
      />
      <input v-else placeholder="资产类别" v-model.trim="category" />
      <UiSelect
        v-if="admin"
        v-model="status"
        label="状态筛选"
        :disabled="busy"
        :options="[
          { value: '', label: '全部状态' },
          { value: '1', label: '已启用' },
          { value: '0', label: '已停用' },
        ]"
        @change="run(() => load(1))"
      />
      <button class="minor" :disabled="busy"><Search />查询</button>
      <button v-if="hasFilters" type="button" class="minor" :disabled="busy" @click="resetFilters">
        重置
      </button>
    </form>
    <div class="scroll" ref="scroll">
      <table v-if="list">
        <thead>
          <tr>
            <th
              v-for="col in users
                ? ['姓名', '账号', '部门', '角色', '状态', '操作']
                : ['资产名称', '编码', '类别', '负责人', '重要度', '响应 SLA', '状态', '操作']"
              :key="col"
            >
              {{ col }}
            </th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="item in list.items" :key="item.id">
            <template v-if="'username' in item"
              ><td>{{ item.realName }}</td>
              <td>{{ item.username }}</td>
              <td>{{ item.department || '—' }}</td>
              <td>
                <UiSelect
                  label="账号角色"
                  :model-value="item.role"
                  :options="roleOptions"
                  :disabled="busy"
                  @update:model-value="askChange(item, 'role', $event)"
                /></td
            ></template>
            <template v-else
              ><td>{{ item.assetName }}</td>
              <td class="mono">{{ item.assetCode }}</td>
              <td>{{ item.category }}</td>
              <td>{{ item.ownerName || '—' }}</td>
              <td class="mono">{{ item.criticality }} / 5</td>
              <td class="mono">{{ item.slaResponseMin }} 分钟</td></template
            >
            <td>
              <span class="enabled-state" :class="{ enabled: item.status }">{{
                item.status ? '启用' : '停用'
              }}</span>
            </td>
            <td>
              <button
                v-if="'username' in item"
                type="button"
                class="link"
                :disabled="busy"
                @click="askChange(item, 'status', 1 - item.status)"
              >
                {{ item.status ? '停用' : '启用' }}</button
              ><button v-else type="button" class="link" @click="edit(item.id)">
                {{ admin ? '编辑' : '详情' }}
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p class="empty" v-if="!list?.total">{{ busy ? '读取中…' : '没有匹配的记录' }}</p>
    <Pager :busy="busy" v-if="list" v-bind="list" @change="run(() => load($event))" />
  </div>

  <dialog ref="modal" @cancel="busy && $event.preventDefault()" @close="modalError = ''">
    <form v-if="asset" class="stack" @submit.prevent="save">
      <div class="row between">
        <h3>{{ asset.id ? (admin ? '编辑资产' : '资产详情') : '新增资产' }}</h3>
        <button type="button" :disabled="busy" aria-label="关闭" @click="modal?.close()"><X /></button>
      </div>
      <div v-if="modalError" class="alert" role="alert">{{ modalError }}</div>
      <fieldset class="stack" :disabled="!admin || busy">
        <label
          >资产编码<input required maxlength="32" v-model.trim="asset.assetCode" :disabled="!!asset.id"
        /></label>
        <label>名称<input required maxlength="100" v-model.trim="asset.assetName" /></label>
        <div class="pair">
          <label>类别<input required maxlength="64" v-model.trim="asset.category" /></label
          ><label>负责人<input maxlength="64" v-model.trim="asset.ownerName" /></label>
        </div>
        <div class="pair">
          <label
            >重要度<input
              type="number"
              min="1"
              max="5"
              step="1"
              required
              v-model="asset.criticality" /></label
          ><label
            >响应 SLA（分钟）<input
              type="number"
              min="1"
              step="1"
              required
              v-model="asset.slaResponseMin"
          /></label>
        </div>
        <label
          >状态<UiSelect
            label="资产状态"
            v-model="asset.status"
            :options="statusOptions"
            :disabled="!admin || busy"
        /></label>
        <button class="primary" v-if="admin" :disabled="busy">
          {{ busy ? '保存中…' : '保存资产' }}
        </button>
      </fieldset>
    </form>
  </dialog>

  <dialog
    ref="confirmModal"
    @cancel="busy && $event.preventDefault()"
    @close="((pendingChange = undefined), (confirmError = ''))"
  >
    <form v-if="pendingChange" class="stack" @submit.prevent="confirmApply">
      <div class="row between">
        <h3>确认账号变更</h3>
        <button type="button" :disabled="busy" aria-label="关闭" @click="confirmModal?.close()">
          <X />
        </button>
      </div>
      <p>
        确认将账号 <b>{{ pendingChange.user.username }}</b
        >（{{ pendingChange.user.realName }}）{{ pendingChange.text }}？
      </p>
      <div v-if="pendingChange.user.id === session.user?.id" class="alert warn">
        你正在修改当前登录的管理员账号。若停用或降级，生效后将立即失去当前管理权限或需要重新登录。
      </div>
      <div v-if="confirmError" class="alert" role="alert">{{ confirmError }}</div>
      <div class="row between">
        <button type="button" class="minor" :disabled="busy" @click="confirmModal?.close()">取消</button>
        <button class="primary" :disabled="busy">{{ busy ? '提交中…' : '确认变更' }}</button>
      </div>
    </form>
  </dialog>
</template>
