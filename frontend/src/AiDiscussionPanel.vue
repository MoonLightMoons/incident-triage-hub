<script setup lang="ts">
import { ref, watch, nextTick, onBeforeUnmount } from 'vue'
import { Sparkles, Compass, Send, MessageSquare, ArrowUpRight } from 'lucide-vue-next'
import { api, tell, useSession } from './api'
import { date, type Assessment, type DiscussionExchange, type DiscussionItem } from './domain'
import { renderMarkdown } from './markdown'

const props = defineProps<{
  incidentId: number
  canDiscuss: boolean
}>()
const emit = defineEmits<{
  assessed: [assessment: Assessment]
  viewHistory: []
}>()

const session = useSession()
const items = ref<DiscussionItem[]>([])
const loading = ref(false)
const sending = ref(false)
const pendingUserText = ref('')
const streamingText = ref('')
const errorText = ref('')
const input = ref('')
const generateAssessment = ref(true)
const feed = ref<HTMLElement>()

const quickPrompts = [
  '我刚核实仅单个节点异常，主库与其余节点正常，请结合新线索重新评估影响面和等级。',
  '目前已有临时绕过方案，影响用户数有限，请帮我分析是否适合下调等级并给出理由。',
  '请结合本单关联资产与已有处置进展，给出下一步分阶段排查和止血建议。',
]

let seq = 0
let controller: AbortController | null = null

function abortStream() {
  controller?.abort()
  controller = null
}

onBeforeUnmount(abortStream)

async function scrollToBottom() {
  await nextTick()
  if (feed.value) {
    feed.value.scrollTop = feed.value.scrollHeight
  }
}

async function fetchList() {
  const cur = ++seq
  loading.value = true
  errorText.value = ''
  try {
    const res = await api<DiscussionItem[]>(`/incidents/${props.incidentId}/ai-discussions`)
    if (cur !== seq) return
    items.value = res
    scrollToBottom()
  } catch (e) {
    if (cur !== seq) return
    errorText.value = e instanceof Error ? e.message : '讨论记录加载失败'
  } finally {
    if (cur === seq) loading.value = false
  }
}

watch(
  () => props.incidentId,
  () => {
    abortStream()
    items.value = []
    input.value = ''
    pendingUserText.value = ''
    streamingText.value = ''
    sending.value = false
    errorText.value = ''
    fetchList()
  },
  { immediate: true },
)

async function send() {
  const text = input.value.trim()
  if (!text || sending.value || !props.canDiscuss) return

  abortStream()
  controller = new AbortController()
  sending.value = true
  errorText.value = ''
  pendingUserText.value = text
  streamingText.value = ''
  input.value = ''
  scrollToBottom()

  const token = sessionStorage.getItem('access')
  let completed = false

  try {
    const resp = await fetch(`/api/incidents/${props.incidentId}/ai-discussions/stream`, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        ...(token ? { Authorization: 'Bearer ' + token } : {}),
      },
      body: JSON.stringify({
        message: text,
        generateAssessment: generateAssessment.value,
      }),
      signal: controller.signal,
    })

    const contentType = resp.headers.get('content-type') || ''
    if (!resp.ok || !contentType.includes('text/event-stream') || !resp.body) {
      let reason = '发送讨论失败'
      try {
        const errBody = await resp.json()
        if (errBody?.code && token && [40101, 40301, 40302].includes(errBody.code)) {
          window.dispatchEvent(new CustomEvent('session-change', { detail: errBody.code }))
        }
        reason =
          (errBody?.message || reason) + (errBody?.requestId ? ' · ' + errBody.requestId : '')
      } catch {
        // 非 JSON 响应保持默认提示
      }
      throw new Error(reason)
    }

    const reader = resp.body.getReader()
    const decoder = new TextDecoder('utf-8')
    let buffer = ''

    const handleEventBlock = (block: string) => {
      let eventName = 'message'
      const dataLines: string[] = []
      for (const rawLine of block.split('\n')) {
        const line = rawLine.replace(/\r$/, '')
        if (line.startsWith('event:')) {
          eventName = line.slice(6).trim()
        } else if (line.startsWith('data:')) {
          dataLines.push(line.slice(5).trimStart())
        }
      }
      if (!dataLines.length) return
      const payloadStr = dataLines.join('\n')
      let parsed: unknown
      try {
        parsed = JSON.parse(payloadStr)
      } catch {
        return
      }
      if (eventName === 'delta') {
        const delta = (parsed as { text?: string }).text
        if (delta) {
          streamingText.value += delta
          scrollToBottom()
        }
      } else if (eventName === 'done') {
        const exchange = parsed as DiscussionExchange
        items.value.push(exchange.userMessage, exchange.assistantMessage)
        pendingUserText.value = ''
        streamingText.value = ''
        completed = true
        scrollToBottom()
        if (exchange.assessment) {
          tell(
            `AI 讨论完成，已生成新评估 #${exchange.assessment.id}（${exchange.assessment.suggestedSeverity} · ${exchange.assessment.impactScore} 分）`,
          )
          emit('assessed', exchange.assessment)
        }
      } else if (eventName === 'error') {
        const msg = (parsed as { message?: string }).message || 'AI 讨论处理失败'
        errorText.value = msg
      }
    }

    while (true) {
      const { value, done } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true })
      const normalized = buffer.replace(/\r\n/g, '\n')
      const parts = normalized.split('\n\n')
      buffer = parts.pop() || ''
      for (const part of parts) {
        if (part.trim()) handleEventBlock(part)
      }
    }
    if (buffer.trim()) {
      handleEventBlock(buffer.replace(/\r\n/g, '\n'))
    }
    if (!completed && !errorText.value) {
      // 若流意外提前断开但无显式 error，刷新一次历史确认服务端是否已落库
      await fetchList()
    }
  } catch (e) {
    if ((e as Error)?.name === 'AbortError') return
    errorText.value = e instanceof Error ? e.message : '发送讨论失败'
    if (!completed) {
      input.value = pendingUserText.value
    }
  } finally {
    sending.value = false
    pendingUserText.value = ''
    streamingText.value = ''
    controller = null
  }
}
</script>

<template>
  <div class="discussion stack">
    <div class="disc-banner">
      <MessageSquare />
      <span>
        AI 已自动关联本工单描述、资产重要度、最新评估与近期处置记录，支持实时流式 Markdown 研判与多轮追问。
      </span>
    </div>

    <div v-if="errorText" class="alert" role="alert">{{ errorText }}</div>

    <div ref="feed" class="disc-feed stack">
      <p v-if="loading && !items.length" class="empty">正在读取 AI 讨论记录…</p>
      <div v-else-if="!items.length && !pendingUserText" class="disc-empty stack">
        <p>还没有与 AI 展开讨论。你可以直接输入排查线索，或点选下方快捷问题开始：</p>
        <div v-if="canDiscuss" class="disc-prompts">
          <button
            v-for="p in quickPrompts"
            :key="p"
            type="button"
            class="prompt-btn"
            :disabled="sending"
            @click="input = p"
          >
            {{ p }}
          </button>
        </div>
      </div>

      <template v-for="msg in items" :key="msg.id">
        <div v-if="msg.role === 'USER'" class="bubble user">
          <div class="bubble-meta row between">
            <b>{{ msg.operatorName }}</b>
            <small class="mono">{{ date(msg.createdAt) }}</small>
          </div>
          <p>{{ msg.content }}</p>
        </div>

        <div v-else class="bubble assistant">
          <div class="bubble-meta row between" style="flex-wrap: wrap; gap: 6px">
            <span class="engine-pill" :class="msg.engineType === 'LLM_API' ? 'llm' : 'rule'">
              <Sparkles v-if="msg.engineType === 'LLM_API'" />
              <Compass v-else />
              {{ msg.engineType === 'LLM_API' ? 'AI · ' + (msg.modelName || 'LLM') : '本地规则引擎' }}
            </span>
            <small class="mono">
              <template v-if="msg.latencyMs != null">{{ msg.latencyMs }} ms · </template
              >{{ date(msg.createdAt) }}
            </small>
          </div>
          <div class="md-body" v-html="renderMarkdown(msg.content)"></div>
          <div v-if="msg.assessmentId" class="bubble-foot row between">
            <span class="pill">已结合本次讨论生成评估 #{{ msg.assessmentId }}（定级时可选作参考）</span>
            <button type="button" class="link" @click="$emit('viewHistory')">
              查看评估历史<ArrowUpRight />
            </button>
          </div>
        </div>
      </template>

      <div v-if="pendingUserText" class="bubble user">
        <div class="bubble-meta row between">
          <b>{{ session.user?.realName || '我' }}</b>
          <small>刚刚</small>
        </div>
        <p>{{ pendingUserText }}</p>
      </div>

      <div v-if="sending" class="bubble assistant streaming">
        <div class="bubble-meta row between">
          <span class="engine-pill llm"><Sparkles />AI 正在流式研判…</span>
        </div>
        <div v-if="streamingText" class="md-body" v-html="renderMarkdown(streamingText)"></div>
        <span class="stream-cursor" aria-hidden="true"></span>
      </div>
    </div>

    <form v-if="canDiscuss" class="disc-composer stack" @submit.prevent="send">
      <textarea
        v-model="input"
        rows="3"
        maxlength="2000"
        :disabled="sending"
        placeholder="输入你的现场排查结论、影响面核实情况或对原评估的疑问…（Ctrl + Enter 快捷发送）"
        @keydown.ctrl.enter.prevent="send"
      ></textarea>
      <div class="row between" style="flex-wrap: wrap; gap: 10px">
        <label class="gen-check">
          <input type="checkbox" v-model="generateAssessment" :disabled="sending" />
          <span>同时生成新版评估记录（不改写已定级快照）</span>
        </label>
        <div class="row">
          <span class="counter">{{ input.length }} / 2000</span>
          <button class="primary" :disabled="sending || !input.trim()">
            <Send />{{ sending ? '输出中…' : '发送讨论' }}
          </button>
        </div>
      </div>
    </form>
    <p v-else class="sub">当前工单状态已结束讨论，仅支持查阅历史记录。</p>
  </div>
</template>

<style scoped>
.disc-banner {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 10px 14px;
  border-radius: 11px;
  background: #f2f9fe;
  border: 1px solid #cce3f2;
  color: #215170;
  font-size: 12.5px;
  line-height: 1.5;
}
.disc-banner svg {
  color: var(--sea);
  width: 16px;
  height: 16px;
}
.disc-feed {
  max-height: 460px;
  overflow-y: auto;
  padding: 6px 4px 6px 2px;
  gap: 12px;
  scrollbar-width: thin;
}
.disc-empty {
  padding: 18px 14px;
  border-radius: 12px;
  background: #f8fbfd;
  border: 1px dashed #cddce8;
  gap: 12px;
}
.disc-empty p {
  font-size: 13px;
  color: var(--muted);
}
.disc-prompts {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.prompt-btn {
  justify-content: flex-start;
  text-align: left;
  white-space: normal;
  padding: 9px 12px;
  border-radius: 10px;
  background: #fff;
  border: 1px solid #d4e3ee;
  color: var(--ink-2);
  font-size: 13px;
  line-height: 1.5;
}
.prompt-btn:hover:not(:disabled) {
  border-color: var(--sea);
  background: #f0f8fd;
  color: var(--sea);
}
.bubble {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 14px 16px;
  border-radius: 14px;
  max-width: 94%;
}
.bubble.user {
  align-self: flex-end;
  background: linear-gradient(155deg, #eaf5fc 0%, #e1f1fb 100%);
  border: 1px solid #bfe0f5;
}
.bubble.user p {
  font-size: 13.5px;
  line-height: 1.72;
}
.bubble.user b {
  font-size: 12.5px;
  color: #0b4a70;
}
.bubble.assistant {
  align-self: flex-start;
  width: min(100%, 94%);
  background: #fff;
  border: 1px solid var(--line);
  box-shadow: 0 2px 10px -4px rgba(14, 42, 66, 0.08);
}
.bubble.streaming {
  background: #fafdff;
  border-color: #9ed2ee;
}
.stream-cursor {
  display: inline-block;
  width: 7px;
  height: 15px;
  border-radius: 2px;
  background: var(--sea);
  animation: blink 0.9s steps(2, start) infinite;
}
@keyframes blink {
  to {
    opacity: 0.15;
  }
}
.bubble-foot {
  padding-top: 8px;
  border-top: 1px solid var(--line-soft);
  flex-wrap: wrap;
  gap: 8px;
  font-size: 12px;
}
.disc-composer {
  gap: 10px;
  padding-top: 10px;
  border-top: 1px solid var(--line-soft);
}
.gen-check {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 13px;
  color: var(--ink-2);
  cursor: pointer;
}
.gen-check input[type='checkbox'] {
  width: 15px;
  height: 15px;
  accent-color: var(--sea);
  cursor: pointer;
}
</style>
