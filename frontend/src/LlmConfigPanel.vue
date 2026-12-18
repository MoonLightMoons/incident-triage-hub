<script setup lang="ts">
import { ref, computed } from 'vue'
import { Sparkles, Save, RotateCcw, KeyRound, Trash2, PlugZap } from 'lucide-vue-next'
import { api, useSession, useTask, tell } from './api'
import type { LlmConfigView, LlmConnectionTestResult } from './domain'

const session = useSession()
const admin = computed(() => session.role === 'ADMIN')
const { run, busy } = useTask()

const saved = ref<LlmConfigView>()
const loading = ref(false)
const testing = ref(false)
const testResult = ref<LlmConnectionTestResult>()
const loadError = ref('')
const formError = ref('')

const enabled = ref(false)
const baseUrl = ref('')
const modelName = ref('')
const apiKey = ref('')
const clearApiKey = ref(false)
const temperature = ref(0.3)
const maxTokens = ref<string | number>('')
const connectTimeoutMs = ref(3000)
const readTimeoutMs = ref(15000)
const systemPrompt = ref('')

function hydrate(v: LlmConfigView) {
  enabled.value = v.enabled
  baseUrl.value = v.baseUrl
  modelName.value = v.modelName
  apiKey.value = ''
  clearApiKey.value = false
  temperature.value = v.temperature
  maxTokens.value = v.maxTokens == null ? '' : String(v.maxTokens)
  connectTimeoutMs.value = v.connectTimeoutMs
  readTimeoutMs.value = v.readTimeoutMs
  systemPrompt.value = v.systemPrompt
}

function parseMaxTokens(val: string | number | null | undefined): number | null {
  if (val === null || val === undefined) return null
  const text = String(val).trim()
  return text === '' ? null : Number(text)
}

const dirty = computed(() => {
  const s = saved.value
  if (!s) return false
  const curMax = parseMaxTokens(maxTokens.value)
  return (
    enabled.value !== s.enabled ||
    baseUrl.value.trim() !== s.baseUrl ||
    modelName.value.trim() !== s.modelName ||
    apiKey.value.trim() !== '' ||
    clearApiKey.value ||
    Number(temperature.value) !== s.temperature ||
    curMax !== s.maxTokens ||
    Number(connectTimeoutMs.value) !== s.connectTimeoutMs ||
    Number(readTimeoutMs.value) !== s.readTimeoutMs ||
    systemPrompt.value.trim() !== s.systemPrompt
  )
})

async function fetchConfig() {
  loading.value = true
  loadError.value = ''
  formError.value = ''
  try {
    const res = await api<LlmConfigView>('/llm-config')
    saved.value = res
    hydrate(res)
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : 'AI 模型配置加载失败'
    tell(loadError.value, true)
  } finally {
    loading.value = false
  }
}

fetchConfig()

function revert() {
  if (!saved.value) return
  hydrate(saved.value)
  formError.value = ''
  testResult.value = undefined
}

function buildPayload() {
  const parsedMax = parseMaxTokens(maxTokens.value)
  if (parsedMax !== null && (!Number.isInteger(parsedMax) || parsedMax < 1)) {
    formError.value = '最大输出 Token 必须为正整数（或留空不限制）'
    return null
  }
  return {
    enabled: enabled.value,
    baseUrl: baseUrl.value.trim(),
    apiKey: apiKey.value.trim() || null,
    clearApiKey: clearApiKey.value,
    modelName: modelName.value.trim(),
    temperature: Number(temperature.value),
    maxTokens: parsedMax,
    connectTimeoutMs: Number(connectTimeoutMs.value),
    readTimeoutMs: Number(readTimeoutMs.value),
    systemPrompt: systemPrompt.value.trim(),
  }
}

async function testConnection() {
  if (testing.value || busy.value) return
  formError.value = ''
  testResult.value = undefined
  const payload = buildPayload()
  if (!payload) return
  const hasFinalKey =
    !clearApiKey.value && (apiKey.value.trim() !== '' || Boolean(saved.value?.apiKeyConfigured))
  if (!payload.baseUrl) {
    formError.value = '测试连接前请填写服务地址（Base URL）'
    return
  }
  if (!payload.modelName) {
    formError.value = '测试连接前请填写模型名称'
    return
  }
  if (!hasFinalKey) {
    formError.value = '测试连接前请配置 API Key'
    return
  }

  testing.value = true
  try {
    const res = await api<LlmConnectionTestResult>('/llm-config/test', 'POST', payload)
    testResult.value = res
    tell(res.ok ? `模型连通正常（${res.latencyMs} ms）` : res.message, !res.ok)
  } catch (e) {
    formError.value = e instanceof Error ? e.message : '测试连接失败'
  } finally {
    testing.value = false
  }
}

function saveConfig() {
  formError.value = ''
  testResult.value = undefined
  const payload = buildPayload()
  if (!payload) return
  const hasFinalKey =
    !clearApiKey.value && (apiKey.value.trim() !== '' || Boolean(saved.value?.apiKeyConfigured))
  if (enabled.value) {
    if (!payload.baseUrl) {
      formError.value = '启用外部模型时必须填写服务地址（Base URL）'
      return
    }
    if (!payload.modelName) {
      formError.value = '启用外部模型时必须填写模型名称'
      return
    }
    if (!hasFinalKey) {
      formError.value = '启用外部模型时必须配置 API Key'
      return
    }
  }

  run(
    async () => {
      const updated = await api<LlmConfigView>('/llm-config', 'PUT', payload)
      saved.value = updated
      hydrate(updated)
      tell('AI 模型配置已保存并立即生效')
    },
    {
      onError(e) {
        formError.value = e instanceof Error ? e.message : '保存 AI 模型配置失败'
      },
    },
  )
}
</script>

<template>
  <div class="stack">
    <p v-if="loading && !saved" class="panel empty">正在读取 AI 模型配置…</p>
    <div v-else-if="loadError && !saved" class="panel stack">
      <div class="alert">{{ loadError }}</div>
      <button type="button" class="minor" @click="fetchConfig">重新加载</button>
    </div>
    <form v-else-if="saved" class="panel stack" @submit.prevent="saveConfig">
      <div class="row between" style="flex-wrap: wrap; gap: 12px">
        <div>
          <h3 class="row">
            <Sparkles />外部大模型配置（Spring AI · OpenAI 兼容协议）
          </h3>
          <small class="sub">
            修改保存后立即热生效，无需重启后端；支持 HTTP 与 HTTPS 服务地址，异常或停用时自动降级本地规则引擎
          </small>
        </div>
        <div class="row" style="flex-wrap: wrap">
          <span class="pill">{{ saved.source === 'DATABASE' ? '数据库动态配置' : '环境变量基线' }}</span>
          <span class="enabled-state" :class="{ enabled: saved.enabled }">
            {{ saved.enabled ? '外部模型已启用' : '已关闭 · 走本地规则' }}
          </span>
        </div>
      </div>

      <div v-if="formError" class="alert" role="alert">{{ formError }}</div>
      <div
        v-if="testResult"
        class="test-result"
        :class="testResult.ok ? 'ok' : 'fail'"
        role="status"
      >
        <strong>{{ testResult.ok ? '连通测试通过' : '连通测试失败' }}</strong>
        <span>{{ testResult.message }}</span>
        <small class="mono">{{ testResult.modelName }} · {{ testResult.latencyMs }} ms</small>
      </div>

      <fieldset class="stack" :disabled="!admin || busy || testing">
        <label class="toggle-row">
          <input type="checkbox" v-model="enabled" />
          <span>
            <strong>启用外部大模型进行预评估、复评与多轮研判讨论</strong>
            <small class="sub">关闭后所有 AI 评估与讨论将直接由本地规则引擎处理</small>
          </span>
        </label>

        <div class="pair">
          <label>
            服务地址（Base URL，含版本路径，勿加 /chat/completions）
            <input
              v-model.trim="baseUrl"
              maxlength="255"
              placeholder="例如 https://api.deepseek.com/v1 或 http://127.0.0.1:11434/v1"
            />
          </label>
          <label>
            模型名称（Model）
            <input
              v-model.trim="modelName"
              maxlength="128"
              placeholder="例如 deepseek-chat / qwen-plus / gpt-4o-mini"
            />
          </label>
        </div>

        <div v-if="admin" class="stack" style="gap: 8px">
          <label>
            <span class="label-row">
              <span>API Key（仅写入后端，接口与审计日志永不回显明文）</span>
              <span v-if="saved.apiKeyConfigured && !clearApiKey" class="pill mono">
                <KeyRound style="width: 13px; height: 13px" />已配置 {{ saved.apiKeyMasked }}
              </span>
              <span v-else-if="clearApiKey" class="pill">保存后将清除已存密钥</span>
              <span v-else class="counter">未配置</span>
            </span>
            <div class="row">
              <input
                v-model="apiKey"
                type="password"
                autocomplete="new-password"
                maxlength="255"
                :placeholder="
                  saved.apiKeyConfigured && !clearApiKey
                    ? '已保存密钥，留空保持不变；输入新值则覆盖'
                    : '输入模型服务 API Key'
                "
                @input="clearApiKey = false"
              />
              <button
                v-if="saved.apiKeyConfigured && !clearApiKey"
                type="button"
                class="minor"
                @click="((clearApiKey = true), (apiKey = ''))"
              >
                <Trash2 />清除密钥
              </button>
            </div>
          </label>
        </div>
        <div v-else class="info-cell">
          <small>API Key 状态</small>
          <strong class="mono">{{
            saved.apiKeyConfigured ? '已配置（' + saved.apiKeyMasked + '）' : '未配置'
          }}</strong>
        </div>

        <div class="param-grid">
          <label>
            采样温度（Temperature，0–2）
            <input type="number" min="0" max="2" step="0.05" required v-model.number="temperature" />
          </label>
          <label>
            最大输出 Token（留空不限制）
            <input
              type="number"
              min="1"
              step="1"
              v-model="maxTokens"
              placeholder="留空不限制（推荐）"
            />
          </label>
          <label>
            连接超时（毫秒）
            <input type="number" min="500" max="60000" step="100" required v-model.number="connectTimeoutMs" />
          </label>
          <label>
            读取超时（毫秒）
            <input type="number" min="1000" max="120000" step="500" required v-model.number="readTimeoutMs" />
          </label>
        </div>

        <label>
          <span class="label-row">
            <span>自定义系统提示词（System Prompt，留空使用默认运维专家角色）</span>
            <span class="counter">{{ systemPrompt.length }} / 4000</span>
          </span>
          <textarea
            v-model="systemPrompt"
            rows="4"
            maxlength="4000"
            placeholder="例如：你是高校信息中心 SRE 分诊专家，评估时重点关注教务选课、统一认证、核心数据库与校园网影响面，给出可立即执行的止血步骤…"
          ></textarea>
        </label>

        <div v-if="admin" class="row" style="justify-content: flex-end; flex-wrap: wrap">
          <button type="button" class="minor" :disabled="busy || testing" @click="testConnection">
            <PlugZap />{{ testing ? '测试中…' : '测试连接' }}
          </button>
          <button type="button" class="minor" :disabled="busy || testing || !dirty" @click="revert">
            <RotateCcw />还原
          </button>
          <button class="primary" :disabled="busy || testing || !dirty">
            <Save />{{ busy ? '保存中…' : '保存模型配置' }}
          </button>
        </div>
      </fieldset>
    </form>
  </div>
</template>

<style scoped>
.toggle-row {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  padding: 14px 16px;
  border-radius: 12px;
  background: #f5fafe;
  border: 1px solid #cce3f2;
  cursor: pointer;
}
.toggle-row input[type='checkbox'] {
  width: 18px;
  height: 18px;
  margin-top: 2px;
  flex: none;
  accent-color: var(--sea);
  cursor: pointer;
}
.param-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 14px;
}
.test-result {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  border-radius: 10px;
  font-size: 13.5px;
  border: 1px solid transparent;
}
.test-result.ok {
  background: #edf9f3;
  border-color: #a9dec2;
  color: #145b39;
}
.test-result.fail {
  background: #fff1f0;
  border-color: #f3b5b0;
  color: #9e2621;
}
.test-result small {
  margin-left: auto;
  opacity: 0.8;
}
@media (max-width: 960px) {
  .param-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 600px) {
  .param-grid {
    grid-template-columns: 1fr;
  }
}
</style>
