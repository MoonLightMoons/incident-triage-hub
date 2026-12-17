<script setup lang="ts">
import { ref } from 'vue'
import { useRoute } from 'vue-router'
import { Plus, Search, X } from 'lucide-vue-next'
import { api, useTask, useSession, tell } from './api'
import { roles, type Asset, type Person, type Page, type Role } from './domain'
import Pager from './Pager.vue'
const users = useRoute().path === '/users',
  admin = useSession().role === 'ADMIN'
const search = ref(''),
  status = ref(''),
  category = ref(''),
  role = ref('')
const list = ref<Page<Asset> | Page<Person>>(),
  modal = ref<HTMLDialogElement>()
const asset = ref<Partial<Asset>>(),
  { busy, run } = useTask()
async function load(page = 1) {
  const params = { status: status.value || undefined, page, size: 12 }
  list.value = users
    ? await api<Page<Person>>('/users', 'GET', {
        ...params,
        username: search.value,
        role: role.value || undefined,
      })
    : await api<Page<Asset>>('/assets', 'GET', {
        ...params,
        keyword: search.value,
        category: category.value,
      })
}
run(() => load())
function edit(id?: number) {
  run(async () => {
    asset.value = id
      ? await api<Asset>('/assets/' + id)
      : { criticality: 3, slaResponseMin: 30, status: 1 }
    modal.value?.showModal()
  })
}
function save() {
  run(async () => {
    const { id, assetCode, ...rest } = asset.value!
    await api(id ? '/assets/' + id : '/assets', id ? 'PUT' : 'POST', id ? rest : { ...rest, assetCode })
    modal.value?.close()
    tell('资产已保存')
    await load(id ? list.value?.page : 1)
  })
}
function change(user: Person, kind: 'role' | 'status', value: string | number) {
  const text = kind === 'role' ? '改为' + roles[value as Role] : value ? '启用' : '停用'
  if (!confirm('确认将账号 ' + user.username + ' ' + text + '？')) return
  run(async () => {
    await api('/users/' + user.id + '/' + kind, 'PUT', { [kind]: value })
    tell('账号已更新')
    await load(list.value?.page)
  })
}
function select(user: Person, event: Event) {
  const el = event.target as HTMLSelectElement,
    val = el.value
  el.value = user.role
  change(user, 'role', val)
}
</script>
<template>
  <div class="titlebar row between">
    <h1>{{ users ? '用户管理' : '资产目录' }}</h1>
    <button class="primary" v-if="!users && admin" @click="edit()"><Plus />新增资产</button>
  </div>
  <div class="panel stack">
    <form class="row tools" @submit.prevent="run(() => load())">
      <input v-model.trim="search" :placeholder="users ? '搜索用户名' : '搜索名称或资产编码'" />
      <select v-if="users" v-model="role" @change="run(() => load())">
        <option value="">全部角色</option>
        <option v-for="(v, k) in roles" :key="k" :value="k">{{ v }}</option>
      </select>
      <input v-else placeholder="资产类别" v-model.trim="category" />
      <select v-if="admin" v-model="status" @change="run(() => load())">
        <option value="">全部状态</option>
        <option value="1">已启用</option>
        <option value="0">已停用</option>
      </select>
      <button class="minor" :disabled="busy"><Search />查询</button>
    </form>
    <div class="scroll">
      <table v-if="list">
        <thead>
          <tr>
            <th
              v-for="col in users
                ? ['姓名', '账号', '部门', '角色', '状态', '操作']
                : ['资产名称', '编码', '类别', '重要度', '响应 SLA', '状态', '操作']"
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
                <select
                  aria-label="账号角色"
                  :value="item.role"
                  :disabled="busy"
                  @change="select(item, $event)"
                >
                  <option v-for="(v, k) in roles" :key="k" :value="k">{{ v }}</option>
                </select>
              </td></template
            >
            <template v-else
              ><td>{{ item.assetName }}</td>
              <td>{{ item.assetCode }}</td>
              <td>{{ item.category }}</td>
              <td>{{ item.criticality }} / 5</td>
              <td>{{ item.slaResponseMin }} 分钟</td></template
            >
            <td>{{ item.status ? '启用' : '停用' }}</td>
            <td>
              <button
                v-if="'username' in item"
                class="link"
                :disabled="busy"
                @click="change(item, 'status', 1 - item.status)"
              >
                {{ item.status ? '停用' : '启用' }}</button
              ><button v-else class="link" @click="edit(item.id)">{{ admin ? '编辑' : '详情' }}</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
    <p class="empty" v-if="!list?.total">{{ busy ? '读取中…' : '没有匹配的记录' }}</p>
    <Pager v-if="list" v-bind="list" @change="run(() => load($event))" />
  </div>
  <dialog ref="modal">
    <form v-if="asset" class="stack" @submit.prevent="save">
      <div class="row between">
        <h3>{{ asset.id ? '资产详情' : '新增资产' }}</h3>
        <button type="button" aria-label="关闭" @click="modal?.close()"><X /></button>
      </div>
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
            >重要度<input type="number" min="1" max="5" required v-model="asset.criticality" /></label
          ><label
            >响应 SLA（分钟）<input type="number" min="1" required v-model="asset.slaResponseMin"
          /></label>
        </div>
        <label
          >状态<select v-model="asset.status">
            <option :value="1">启用</option>
            <option :value="0">停用</option>
          </select></label
        >
        <button class="primary" v-if="admin">保存资产</button>
      </fieldset>
    </form>
  </dialog>
</template>
