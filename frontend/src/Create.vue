<script setup lang="ts">
import { ref, reactive, watch } from 'vue'
import { useRouter } from 'vue-router'
import { Sparkles, Send } from 'lucide-vue-next'
import { api, useTask, ApiError, tell } from './api'
import { zone, type Asset, type Suggestion, type Ticket, type Page } from './domain'
import Advice from './Advice.vue'
const assets = ref<Asset[]>([]),
  form = reactive({ title: '', description: '', assetId: 0 })
const router = useRouter(),
  { busy, run } = useTask()
const preview = ref<Suggestion>()
const local = () =>
  new Date(Date.now() - new Date().getTimezoneOffset() * 60000).toISOString().slice(0, 16)
const time = ref(local())
watch([form, time], () => (preview.value = undefined))
async function load() {
  let page = 1
  const all: Asset[] = []
  while (true) {
    const p = await api<Page<Asset>>('/assets', 'GET', { size: 100, page: page++ })
    all.push(...p.items)
    if (!p.items.length || all.length >= p.total) break
  }
  assets.value = all
}
run(load)
function submit(isPreview: boolean) {
  run(async () => {
    if (!form.title || !form.description || !form.assetId) throw Error('请补全标题、描述和资产')
    if (isPreview) {
      preview.value = await api<Suggestion>('/ai/preview-assess', 'POST', form)
      return
    }
    if (!time.value || Date.parse(time.value) > Date.now()) throw Error('发生时间不能晚于当前时间')
    try {
      const ticket = await api<Ticket>('/incidents', 'POST', {
        ...form,
        occurredAt: new Date(time.value).toISOString(),
      })
      await router.replace('/incidents/' + ticket.id)
      tell('工单已上报')
    } catch (e) {
      if (e instanceof ApiError && e.code === 40902) await router.replace('/incidents')
      throw e
    }
  })
}
</script>
<template>
  <div class="narrow">
    <div class="row between">
      <h1>上报事件</h1>
      <RouterLink class="link" to="/incidents">返回工作台</RouterLink>
    </div>
    <form class="panel stack" @submit.prevent="submit(false)">
      <fieldset class="stack" :disabled="busy">
        <label
          >关联资产<select v-model="form.assetId" required>
            <option disabled :value="0">选择启用的资产</option>
            <option v-for="a in assets" :key="a.id" :value="a.id">
              {{ a.assetName }} · {{ a.assetCode }}
            </option>
          </select></label
        >
        <label>发生时间 · {{ zone }}<input type="datetime-local" required v-model="time" /></label>
        <label
          >标题<input v-model.trim="form.title" required maxlength="120" placeholder="简述出现的问题"
        /></label>
        <label
          >故障描述<textarea
            v-model.trim="form.description"
            required
            maxlength="4000"
            rows="5"
            placeholder="描述现象、影响范围和已尝试的措施，请勿填写敏感信息"
          ></textarea>
        </label>
        <Advice v-if="preview" :value="preview" />
        <div class="row between">
          <button type="button" class="minor" @click="submit(true)"><Sparkles />预评估</button
          ><button class="primary"><Send />{{ busy ? '处理中…' : '提交工单' }}</button>
        </div>
      </fieldset>
    </form>
  </div>
</template>
