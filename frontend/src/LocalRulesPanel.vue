<script setup lang="ts">
import { ref, computed } from 'vue'
import { Plus, RotateCcw, Trash2, X, Sparkles, Compass, Save } from 'lucide-vue-next'
import { api, useSession, useTask, tell } from './api'
import type { LocalRuleConfig, LocalSignalTier } from './domain'

const session = useSession()
const admin = computed(() => session.role === 'ADMIN')
const { run, busy } = useTask()

const critNames: Record<number, string> = {
  1: '一般辅助',
  2: '常规业务',
  3: '重要业务',
  4: '关键系统',
  5: '核心底座',
}

const DEFAULT_CONFIG: LocalRuleConfig = {
  assetScores: [
    { criticality: 1, score: 0 },
    { criticality: 2, score: 10 },
    { criticality: 3, score: 20 },
    { criticality: 4, score: 30 },
    { criticality: 5, score: 40 },
  ],
  signalTiers: [
    {
      bonus: 60,
      keywords: ['全面不可用', '全校断网', '数据损坏', '宕机'],
      affectedScope: '全局或核心业务大面积不可用',
      rootCauseGuess: '疑似核心组件或基础设施故障（数据库 / 网络 / 机房）',
      mitigationSteps: '立即启动应急响应：通知值班负责人与业务方，切换备用链路，保留现场日志与监控快照',
    },
    {
      bonus: 35,
      keywords: ['核心接口超时', '部分不可用', '登录失败'],
      affectedScope: '核心功能大面积不可用，存在大量用户受影响',
      rootCauseGuess: '疑似接入层或应用服务异常（进程退出、连接池耗尽、网关错误）',
      mitigationSteps: '检查服务进程与依赖组件状态，必要时重启节点，观察连接数与错误率变化',
    },
    {
      bonus: 15,
      keywords: ['偶发超时', '响应慢'],
      affectedScope: '局部功能异常或性能下降，存在可用绕过方案',
      rootCauseGuess: '疑似局部服务或数据异常（慢查询、单节点故障、配置错误）',
      mitigationSteps: '查看应用与数据库日志定位异常接口，扩容或回滚最近一次变更',
    },
  ],
}

function cloneConfig(cfg: LocalRuleConfig): LocalRuleConfig {
  return {
    assetScores: cfg.assetScores.map((a) => ({ ...a })),
    signalTiers: cfg.signalTiers.map((t) => ({ ...t, keywords: [...t.keywords] })),
  }
}

const saved = ref<LocalRuleConfig>()
const draft = ref<LocalRuleConfig>()
const kwInputs = ref<string[]>([])
const loading = ref(false)
const loadError = ref('')
const formError = ref('')

const dirty = computed(
  () => !!saved.value && !!draft.value && JSON.stringify(saved.value) !== JSON.stringify(draft.value),
)

function syncInputs(cfg: LocalRuleConfig) {
  kwInputs.value = cfg.signalTiers.map(() => '')
}

async function fetchConfig() {
  loading.value = true
  loadError.value = ''
  formError.value = ''
  try {
    const res = await api<LocalRuleConfig>('/local-rules')
    saved.value = cloneConfig(res)
    draft.value = cloneConfig(res)
    syncInputs(res)
  } catch (e) {
    loadError.value = e instanceof Error ? e.message : '本地评分规则加载失败'
    tell(loadError.value, true)
  } finally {
    loading.value = false
  }
}

fetchConfig()

function tierTone(bonus: number) {
  if (bonus >= 50) return 'P0'
  if (bonus >= 30) return 'P1'
  return 'P2'
}

function addKeyword(tierIndex: number) {
  if (!draft.value) return
  const raw = (kwInputs.value[tierIndex] || '').trim()
  if (!raw) return
  formError.value = ''
  const parts = raw
    .split(/[,，、;\n]+/)
    .map((s) => s.trim())
    .filter(Boolean)
  if (!parts.length) return

  const existing = new Set(
    draft.value.signalTiers.flatMap((t) => t.keywords.map((k) => k.toLowerCase())),
  )
  const target = draft.value.signalTiers[tierIndex]
  const duplicates: string[] = []
  for (const part of parts) {
    if (part.length > 64) {
      formError.value = `信号词「${part.slice(0, 12)}…」超过 64 个字符`
      return
    }
    if (existing.has(part.toLowerCase())) {
      duplicates.push(part)
      continue
    }
    if (target.keywords.length >= 50) {
      formError.value = '单个档位最多支持 50 个信号词'
      break
    }
    target.keywords.push(part)
    existing.add(part.toLowerCase())
  }
  kwInputs.value[tierIndex] = ''
  if (duplicates.length) {
    formError.value = `已忽略重复信号词：${duplicates.join('、')}`
  }
}

function removeKeyword(tierIndex: number, kwIndex: number) {
  draft.value?.signalTiers[tierIndex].keywords.splice(kwIndex, 1)
  formError.value = ''
}

function addTier() {
  if (!draft.value) return
  if (draft.value.signalTiers.length >= 20) {
    formError.value = '最多支持配置 20 个信号词档位'
    return
  }
  formError.value = ''
  const newTier: LocalSignalTier = {
    bonus: 25,
    keywords: [],
    affectedScope: '',
    rootCauseGuess: '',
    mitigationSteps: '',
  }
  draft.value.signalTiers.push(newTier)
  kwInputs.value.push('')
}

function removeTier(index: number) {
  draft.value?.signalTiers.splice(index, 1)
  kwInputs.value.splice(index, 1)
  formError.value = ''
}

function revertDraft() {
  if (!saved.value) return
  draft.value = cloneConfig(saved.value)
  syncInputs(saved.value)
  formError.value = ''
}

function applyDefault() {
  draft.value = cloneConfig(DEFAULT_CONFIG)
  syncInputs(DEFAULT_CONFIG)
  formError.value = ''
  tell('已填入默认评分规则，点击「保存本地规则」生效')
}

function saveConfig() {
  if (!draft.value) return
  formError.value = ''
  // 先尝试把未回车的关键词输入框自动吸纳
  kwInputs.value.forEach((v, i) => {
    if (v.trim()) addKeyword(i)
  })
  if (formError.value) return

  const payload = cloneConfig(draft.value)
  for (const a of payload.assetScores) {
    const val = Number(a.score)
    if (!Number.isInteger(val) || val < 0 || val > 100) {
      formError.value = `资产重要度 L${a.criticality} 的基础分必须为 0–100 的整数`
      return
    }
    a.score = val
  }
  const seen = new Set<string>()
  for (let i = 0; i < payload.signalTiers.length; i++) {
    const t = payload.signalTiers[i]
    const bonus = Number(t.bonus)
    if (!Number.isInteger(bonus) || bonus < 1 || bonus > 100) {
      formError.value = `第 ${i + 1} 档的加分值必须为 1–100 的整数`
      return
    }
    t.bonus = bonus
    if (!t.keywords.length) {
      formError.value = `第 ${i + 1} 档（+${bonus} 分）至少需要添加 1 个信号词`
      return
    }
    for (const kw of t.keywords) {
      const k = kw.trim().toLowerCase()
      if (!k || seen.has(k)) {
        formError.value = `第 ${i + 1} 档存在空白或跨档重复的信号词「${kw}」`
        return
      }
      seen.add(k)
    }
    t.affectedScope = t.affectedScope.trim()
    t.rootCauseGuess = t.rootCauseGuess.trim()
    t.mitigationSteps = t.mitigationSteps.trim()
    if (!t.affectedScope || !t.rootCauseGuess || !t.mitigationSteps) {
      formError.value = `第 ${i + 1} 档（+${bonus} 分）请补全影响范围、根因推测和处置建议`
      return
    }
  }

  run(
    async () => {
      const updated = await api<LocalRuleConfig>('/local-rules', 'PUT', payload)
      saved.value = cloneConfig(updated)
      draft.value = cloneConfig(updated)
      syncInputs(updated)
      tell('本地评分规则已保存并生效')
    },
    {
      onError(e) {
        formError.value = e instanceof Error ? e.message : '保存本地评分规则失败'
      },
    },
  )
}
</script>

<template>
  <div class="stack">
    <p v-if="loading && !draft" class="panel empty">正在读取本地评分规则…</p>
    <div v-else-if="loadError && !draft" class="panel stack">
      <div class="alert">{{ loadError }}</div>
      <button type="button" class="minor" @click="fetchConfig">重新加载</button>
    </div>
    <template v-else-if="draft">
      <section class="panel stack">
        <div class="row between" style="flex-wrap: wrap; gap: 12px">
          <div>
            <h3 class="row"><Compass />资产重要度基础分（1–5 级）</h3>
            <small class="sub"
              >本地规则总分 = 资产重要度基础分 + 最高命中信号词档位加分（上限 100 分，再按四档区间映射等级）</small
            >
          </div>
          <div v-if="admin" class="row" style="flex-wrap: wrap">
            <button type="button" class="minor" :disabled="busy" @click="applyDefault">恢复默认</button>
            <button type="button" class="minor" :disabled="busy || !dirty" @click="revertDraft">
              <RotateCcw />还原
            </button>
            <button type="button" class="primary" :disabled="busy || !dirty" @click="saveConfig">
              <Save />{{ busy ? '保存中…' : '保存本地规则' }}
            </button>
          </div>
        </div>
        <div v-if="formError" class="alert" role="alert">{{ formError }}</div>
        <div class="crit-grid">
          <div v-for="item in draft.assetScores" :key="item.criticality" class="crit-card">
            <div class="row between">
              <span class="mono crit-code">L{{ item.criticality }}</span>
              <span class="crit-dots" :aria-label="`重要度 ${item.criticality} 级`">
                <i
                  v-for="n in 5"
                  :key="n"
                  :class="{ on: n <= item.criticality }"
                ></i>
              </span>
            </div>
            <small>{{ critNames[item.criticality] }}</small>
            <div v-if="admin" class="crit-input row">
              <input
                type="number"
                min="0"
                max="100"
                step="1"
                :aria-label="`重要度 ${item.criticality} 基础分`"
                :disabled="busy"
                v-model.number="item.score"
              />
              <small>分</small>
            </div>
            <div v-else class="crit-value mono">+{{ item.score }}<small> 分</small></div>
          </div>
        </div>
      </section>

      <section class="panel stack">
        <div class="row between" style="flex-wrap: wrap; gap: 12px">
          <div>
            <h3 class="row"><Sparkles />故障文本信号词加分档位</h3>
            <small class="sub"
              >按加分从高到低匹配标题与故障描述（忽略大小写），仅取最高命中档；保存时自动按加分降序排列</small
            >
          </div>
          <button v-if="admin" type="button" class="minor" :disabled="busy" @click="addTier">
            <Plus />新增档位
          </button>
        </div>

        <p v-if="!draft.signalTiers.length" class="empty">
          当前未配置信号词档位，本地规则将仅按资产重要度基础分评估
        </p>

        <div class="stack">
          <article
            v-for="(tier, idx) in draft.signalTiers"
            :key="idx"
            class="tier-card stack"
            :class="tierTone(tier.bonus)"
          >
            <div class="row between" style="flex-wrap: wrap; gap: 10px">
              <div class="row" style="gap: 10px">
                <span class="tag" :class="tierTone(tier.bonus)">档位 {{ idx + 1 }}</span>
                <label v-if="admin" class="row inline-field">
                  <span>命中加分</span>
                  <input
                    type="number"
                    min="1"
                    max="100"
                    step="1"
                    class="bonus-input"
                    :disabled="busy"
                    v-model.number="tier.bonus"
                  />
                  <span>分</span>
                </label>
                <strong v-else class="mono tier-bonus">+{{ tier.bonus }} 分</strong>
              </div>
              <button
                v-if="admin"
                type="button"
                class="link danger-link"
                :disabled="busy"
                @click="removeTier(idx)"
              >
                <Trash2 />删除档位
              </button>
            </div>

            <div class="stack" style="gap: 8px">
              <small>故障文本信号词（{{ tier.keywords.length }} 个）</small>
              <div class="kw-list">
                <span v-for="(kw, ki) in tier.keywords" :key="kw + ki" class="kw-chip">
                  {{ kw }}
                  <button
                    v-if="admin"
                    type="button"
                    :aria-label="'移除信号词 ' + kw"
                    :disabled="busy"
                    @click="removeKeyword(idx, ki)"
                  >
                    <X />
                  </button>
                </span>
                <span v-if="!tier.keywords.length" class="sub">暂无信号词，请在下方添加</span>
              </div>
              <div v-if="admin" class="row kw-adder">
                <input
                  v-model="kwInputs[idx]"
                  maxlength="128"
                  :disabled="busy"
                  placeholder="输入信号词后按回车添加（可用逗号分隔多个）"
                  @keydown.enter.prevent="addKeyword(idx)"
                />
                <button type="button" class="minor" :disabled="busy" @click="addKeyword(idx)">
                  <Plus />添加
                </button>
              </div>
            </div>

            <div v-if="admin" class="tier-fields">
              <label
                >预设影响范围<input
                  maxlength="1000"
                  :disabled="busy"
                  v-model="tier.affectedScope"
                  placeholder="命中此档时的默认影响范围描述"
              /></label>
              <label
                >预设根因推测<input
                  maxlength="1000"
                  :disabled="busy"
                  v-model="tier.rootCauseGuess"
                  placeholder="命中此档时的默认根因推测"
              /></label>
              <label class="span-2"
                >预设处置建议<textarea
                  rows="2"
                  maxlength="2000"
                  :disabled="busy"
                  v-model="tier.mitigationSteps"
                  placeholder="命中此档时的默认处置建议"
                ></textarea>
              </label>
            </div>
            <div v-else class="tier-readonly stack">
              <p><b>影响范围：</b>{{ tier.affectedScope }}</p>
              <p><b>根因推测：</b>{{ tier.rootCauseGuess }}</p>
              <p><b>处置建议：</b>{{ tier.mitigationSteps }}</p>
            </div>
          </article>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.crit-grid {
  display: grid;
  grid-template-columns: repeat(5, minmax(0, 1fr));
  gap: 12px;
}
.crit-card {
  padding: 14px;
  border-radius: 12px;
  background: #f8fbfd;
  border: 1px solid var(--line-soft);
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.crit-code {
  font-weight: 700;
  color: var(--abyss);
  font-size: 13px;
}
.crit-dots {
  display: inline-flex;
  gap: 3px;
}
.crit-dots i {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #d8e4ec;
}
.crit-dots i.on {
  background: var(--sea);
}
.crit-input {
  gap: 6px;
}
.crit-input input {
  padding: 6px 9px;
  font-family: 'Cascadia Code', Consolas, monospace;
  font-weight: 680;
  font-size: 16px;
}
.crit-value {
  font-size: 22px;
  font-weight: 720;
  color: var(--abyss);
  line-height: 1.2;
}
.tier-card {
  position: relative;
  padding: 18px 18px 18px 22px;
  border-radius: 14px;
  background: #fbfdff;
  border: 1px solid var(--line);
  overflow: hidden;
  gap: 14px;
}
.tier-card::before {
  content: '';
  position: absolute;
  left: 0;
  top: 0;
  bottom: 0;
  width: 4px;
  background: var(--sea);
}
.tier-card.P0::before {
  background: #dc2626;
}
.tier-card.P1::before {
  background: #d97706;
}
.tier-card.P2::before {
  background: #0284c7;
}
.inline-field {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
.bonus-input {
  width: 78px;
  padding: 5px 9px;
  font-family: 'Cascadia Code', Consolas, monospace;
  font-weight: 700;
  text-align: center;
}
.tier-bonus {
  font-size: 16px;
  color: var(--abyss);
}
.danger-link {
  color: #b91c1c;
  font-size: 13px;
}
.danger-link:hover {
  color: #991b1b;
}
.kw-list {
  display: flex;
  flex-wrap: wrap;
  gap: 7px;
}
.kw-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 10px;
  border-radius: 999px;
  background: #eef7fd;
  border: 1px solid #c6e2f4;
  color: #134a6d;
  font-size: 13px;
  font-weight: 540;
}
.kw-chip button {
  width: 16px;
  height: 16px;
  border-radius: 50%;
  color: #4b7490;
}
.kw-chip button:hover {
  background: #d2eaf9;
  color: #0b2c46;
}
.kw-chip svg {
  width: 12px;
  height: 12px;
}
.kw-adder {
  max-width: 480px;
}
.tier-fields {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
}
.tier-fields .span-2 {
  grid-column: 1 / -1;
}
.tier-readonly {
  gap: 6px;
  padding: 12px 14px;
  border-radius: 10px;
  background: #f5f9fc;
  border: 1px solid var(--line-soft);
  font-size: 13px;
}
@media (max-width: 900px) {
  .crit-grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}
@media (max-width: 640px) {
  .crit-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .tier-fields {
    grid-template-columns: 1fr;
  }
}
</style>
