<script setup lang="ts">
import { ref } from 'vue'
import { api, useSession, useTask, tell } from './api'
import { type Rule } from './domain'
const rules = ref<Rule[]>([]),
  selected = ref<Rule>(),
  bands = ref<Rule[]>([]),
  modal = ref<HTMLDialogElement>()
const admin = useSession().role === 'ADMIN',
  { run, busy } = useTask()
run(async () => {
  rules.value = await api<Rule[]>('/severity-rules')
})
function edit(rule: Rule) {
  selected.value = { ...rule }
  bands.value = rules.value.map((r) => ({ ...r }))
  modal.value?.showModal()
}
function save() {
  run(async () => {
    const { id, severityName, slaResolveHours, aiPromptHint } = selected.value!
    let end = 100
    const scoreBands = bands.value.map(({ severityCode, scoreMin, scoreMax }) => {
      if (scoreMax !== end || scoreMin > scoreMax) throw Error('四档分数需从 100 到 0 连续覆盖')
      end = scoreMin - 1
      return { severityCode, scoreMin, scoreMax }
    })
    if (end !== -1) throw Error('最低分必须为 0')
    rules.value = await api<Rule[]>('/severity-rules/' + id, 'PUT', {
      severityName,
      slaResolveHours,
      aiPromptHint,
      scoreBands,
    })
    modal.value?.close()
    tell('分级规则已更新')
  })
}
</script>
<template>
  <div class="titlebar">
    <h1>分级规则</h1>
    <small>影响分与处置时限</small>
  </div>
  <div class="pair">
    <section class="panel stack" v-for="r in rules" :key="r.id">
      <div class="row between">
        <h3 class="row">
          <span class="tag" :class="r.severityCode">{{ r.severityCode }}</span
          >{{ r.severityName }}
        </h3>
        <button v-if="admin" class="link" @click="edit(r)">编辑规则</button>
      </div>
      <strong>{{ r.scoreMin }}–{{ r.scoreMax }} 分 · {{ r.slaResolveHours }} 小时内解决</strong>
      <p>{{ r.aiPromptHint || '暂无说明' }}</p>
    </section>
  </div>
  <dialog ref="modal">
    <form v-if="selected" class="stack" @submit.prevent="save">
      <h3>编辑 {{ selected.severityCode }} 规则</h3>
      <div class="pair">
        <label>名称<input maxlength="32" required v-model.trim="selected.severityName" /></label
        ><label
          >时限（小时）<input required type="number" min="1" v-model="selected.slaResolveHours"
        /></label>
      </div>
      <label>评估提示<textarea maxlength="500" v-model="selected.aiPromptHint"></textarea></label>
      <small>各级分数区间（最低分至最高分）</small>
      <div class="row" v-for="r in bands" :key="r.id">
        {{ r.severityCode
        }}<input
          type="number"
          :aria-label="r.severityCode + '最低分'"
          required
          min="0"
          max="100"
          v-model="r.scoreMin"
        />至<input
          type="number"
          :aria-label="r.severityCode + '最高分'"
          min="0"
          max="100"
          required
          v-model="r.scoreMax"
        />
      </div>
      <div class="row between">
        <button type="button" class="minor" @click="modal?.close()">取消</button
        ><button class="primary" :disabled="busy">保存规则</button>
      </div>
    </form>
  </dialog>
</template>
