<script setup lang="ts">
import { ref, reactive, watch, computed } from 'vue'
import { useRouter } from 'vue-router'
import { Sparkles, Send, RefreshCw } from 'lucide-vue-next'
import { api, ApiError, tell, loadAllAssets } from './api'
import { zone, localInput, type Asset, type Suggestion, type Ticket } from './domain'
import UiSelect from './UiSelect.vue'
import Advice from './Advice.vue'

const assets = ref<Asset[]>([]),
  assetsLoading = ref(false),
  assetsError = ref(''),
  form = reactive({ title: '', description: '', assetId: 0 })

const router = useRouter()
const preview = ref<Suggestion>(),
  previewing = ref(false),
  submitting = ref(false)
const busy = computed(() => previewing.value || submitting.value)
const time = ref(localInput())
const maxTime = ref(localInput())

watch([form, time], () => (preview.value = undefined))

async function loadAssets() {
  if (assetsLoading.value) return
  assetsLoading.value = true
  assetsError.value = ''
  try {
    assets.value = await loadAllAssets()
  } catch (e) {
    assetsError.value = e instanceof Error ? e.message : '资产列表加载失败'
    tell(assetsError.value, true)
  } finally {
    assetsLoading.value = false
  }
}

loadAssets()

async function submit(isPreview: boolean) {
  if (busy.value) return
  if (!form.title || !form.description || !form.assetId) {
    tell('请补全标题、描述和资产', true)
    return
  }
  if (isPreview) {
    previewing.value = true
    try {
      preview.value = await api<Suggestion>('/ai/preview-assess', 'POST', {
        assetId: form.assetId,
        title: form.title,
        description: form.description,
      })
    } catch (e) {
      tell(e instanceof Error ? e.message : '预评估失败', true)
    } finally {
      previewing.value = false
    }
    return
  }

  maxTime.value = localInput()
  if (!time.value || Date.parse(time.value) > Date.now()) {
    tell('发生时间不能晚于当前时间', true)
    return
  }

  submitting.value = true
  try {
    const ticket = await api<Ticket>('/incidents', 'POST', {
      assetId: form.assetId,
      title: form.title,
      description: form.description,
      occurredAt: new Date(time.value).toISOString(),
    })
    await router.replace('/incidents/' + ticket.id)
    tell('工单已上报')
  } catch (e) {
    if (e instanceof ApiError && e.code === 40902) await router.replace('/incidents')
    tell(e instanceof Error ? e.message : '提交失败', true)
  } finally {
    submitting.value = false
  }
}
</script>
<template>
  <div class="narrow">
    <div class="row between">
      <div>
        <span class="eyebrow">NEW INCIDENT</span>
        <h1>上报事件</h1>
      </div>
      <RouterLink class="link" to="/incidents">返回工作台</RouterLink>
    </div>
    <form class="panel stack" @submit.prevent="submit(false)">
      <div v-if="assetsError" class="alert row between">
        <span>{{ assetsError }}</span>
        <button type="button" class="minor" @click="loadAssets"><RefreshCw />重试</button>
      </div>
      <div v-else-if="!assetsLoading && !assets.length" class="alert warn">
        当前暂无可用的启用资产，请联系管理员在资产目录中新增或启用资产后再上报。
      </div>
      <fieldset class="stack" :disabled="busy">
        <label
          >关联资产<UiSelect
            v-model="form.assetId"
            label="关联资产"
            :disabled="assetsLoading || !assets.length || busy"
            :placeholder="assetsLoading ? '正在加载资产…' : '选择启用的资产'"
            :options="assets.map((a) => ({ value: a.id, label: a.assetName + ' · ' + a.assetCode }))"
        /></label>
        <label
          >发生时间 · {{ zone }}<input type="datetime-local" required :max="maxTime" v-model="time"
        /></label>
        <label
          ><span class="label-row"
            >标题<span class="counter">{{ form.title.length }} / 120</span></span
          ><input v-model.trim="form.title" required maxlength="120" placeholder="简述出现的问题"
        /></label>
        <label
          ><span class="label-row"
            >故障描述<span class="counter">{{ form.description.length }} / 4000</span></span
          ><textarea
            v-model.trim="form.description"
            required
            maxlength="4000"
            rows="5"
            placeholder="描述现象、影响范围和已尝试的措施，请勿填写敏感信息"
          ></textarea>
        </label>
        <Advice v-if="preview" :value="preview" />
        <div class="row between">
          <button type="button" class="minor" :disabled="busy || !assets.length" @click="submit(true)">
            <Sparkles />{{ previewing ? '评估中…' : '预评估' }}</button
          ><button class="primary" :disabled="busy || !assets.length">
            <Send />{{ submitting ? '提交中…' : '提交工单' }}
          </button>
        </div>
      </fieldset>
    </form>
  </div>
</template>
