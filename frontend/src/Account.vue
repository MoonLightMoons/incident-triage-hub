<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ArrowRight, LogOut } from 'lucide-vue-next'
import { useSession, api, tell, useTask } from './api'
import { roles, utf8Bytes, safeRedirect } from './domain'
import BrandMark from './BrandMark.vue'

const session = useSession(),
  router = useRouter(),
  route = useRoute()

const register = computed(() => route.path === '/register')
const profile = computed(() => route.path === '/profile')
const initial = computed(() => [...(session.user?.realName || '')][0] || '?')

const username = ref(''),
  password = ref(''),
  confirmPassword = ref(''),
  old = ref(''),
  realName = ref(''),
  department = ref(''),
  phone = ref('')
const { busy, run } = useTask()

function logout() {
  session.clear()
  router.replace('/login')
}

function submit() {
  run(
    async () => {
      if (profile.value && utf8Bytes(old.value) > 72) throw Error('原密码不能超过 72 字节')
      if (utf8Bytes(password.value) > 72) throw Error('密码不能超过 72 字节')
      if ((profile.value || register.value) && password.value !== confirmPassword.value)
        throw Error('两次输入的密码不一致')

      const body = { username: username.value, password: password.value }
      if (profile.value) {
        await api('/auth/password', 'PUT', { oldPassword: old.value, newPassword: password.value })
        logout()
        tell('密码已更新，请重新登录')
        return
      }
      if (register.value) {
        await api('/auth/register', 'POST', {
          ...body,
          realName: realName.value,
          department: department.value || undefined,
          phone: phone.value || undefined,
        })
        try {
          const token = await api<{ accessToken: string }>('/auth/login', 'POST', body)
          sessionStorage.setItem('access', token.accessToken)
          await session.profile()
          await router.replace(safeRedirect(route.query.redirect))
          tell('账号已注册并登录')
          return
        } catch {
          await router.replace('/login')
          tell('账号已注册成功，请直接登录')
          return
        }
      }
      const token = await api<{ accessToken: string }>('/auth/login', 'POST', body)
      sessionStorage.setItem('access', token.accessToken)
      await session.profile()
      await router.replace(safeRedirect(route.query.redirect))
    },
    { clearNotice: true },
  )
}
</script>
<template>
  <div v-if="profile" class="narrow">
    <div v-if="session.user" class="panel profile-banner stack">
      <div class="row between">
        <div class="row" style="gap: 14px">
          <span class="profile-avatar" aria-hidden="true">{{ initial }}</span>
          <div>
            <h2>{{ session.user.realName }}</h2>
            <p>{{ roles[session.user.role] }} · @{{ session.user.username }}</p>
          </div>
        </div>
        <button type="button" class="minor" @click="logout"><LogOut />退出登录</button>
      </div>
      <p>{{ session.user.department || '未填写部门' }} · {{ session.user.phone || '未填写电话' }}</p>
    </div>
    <form class="panel stack" @submit.prevent="submit">
      <h2>修改密码</h2>
      <label
        >原密码<input
          v-model="old"
          type="password"
          autocomplete="current-password"
          required
          maxlength="64"
      /></label>
      <label
        >新密码<input
          v-model="password"
          type="password"
          autocomplete="new-password"
          required
          minlength="8"
          maxlength="64"
          placeholder="8–64 个字符"
      /></label>
      <label
        >确认新密码<input
          v-model="confirmPassword"
          type="password"
          autocomplete="new-password"
          required
          minlength="8"
          maxlength="64"
          placeholder="再次输入新密码"
      /></label>
      <button class="primary" :disabled="busy">
        {{ busy ? '请稍候…' : '保存密码' }}<ArrowRight />
      </button>
    </form>
  </div>

  <div v-else class="auth-stage">
    <aside class="auth-hero">
      <svg class="hero-watermark" viewBox="0 0 240 240" fill="none" aria-hidden="true">
        <circle cx="120" cy="120" r="108" stroke="#bae6fd" stroke-width="1" stroke-dasharray="4 6" />
        <circle cx="120" cy="120" r="78" stroke="#bae6fd" stroke-width="1" />
        <circle cx="120" cy="120" r="46" stroke="#bae6fd" stroke-width="1" />
        <line x1="120" y1="8" x2="120" y2="232" stroke="#bae6fd" stroke-width="1" />
        <line x1="8" y1="120" x2="232" y2="120" stroke="#bae6fd" stroke-width="1" />
        <path d="M120 120L198 42" stroke="#ffffff" stroke-width="2" stroke-linecap="round" />
      </svg>

      <div class="hero-brand">
        <BrandMark :size="36" />
        <div>
          <strong>事件分诊中心</strong>
          <small>INCIDENT TRIAGE HUB · T12</small>
        </div>
      </div>

      <div class="hero-copy">
        <h1>{{ register ? '加入事件分诊协作网络。' : '沉着分诊，精准定级。' }}</h1>
        <p>
          以资产重要度与四档分级规则为锚点，结合 AI 辅助研判与可追溯处置时间线，让每一次异常响应都有据可循、闭环清晰。
        </p>
      </div>

      <div class="hero-spectrum">
        <div class="hero-spectrum-bar" aria-hidden="true">
          <span style="width: 18%; background: #f87171"></span>
          <span style="width: 24%; background: #fbbf24"></span>
          <span style="width: 30%; background: #38bdf8"></span>
          <span style="width: 28%; background: #94a3b8"></span>
        </div>
        <div class="hero-pillars">
          <div><b>01 / TRIAGE</b>AI 与规则双轨研判</div>
          <div><b>02 / TRACK</b>全周期版本乐观锁流转</div>
          <div><b>03 / REVIEW</b>一致率与恢复耗时复盘</div>
        </div>
      </div>
    </aside>

    <form class="auth-form stack" @submit.prevent="submit">
      <h2>{{ register ? '创建上报人账号' : '登录工作台' }}</h2>
      <p class="auth-form-sub">
        {{ register ? '注册后默认授予上报人角色，可立即提交故障事件' : '输入账号凭据以进入事件分诊工作台' }}
      </p>
      <label
        >用户名<input
          v-model.trim="username"
          autocomplete="username"
          required
          :pattern="register ? '[a-zA-Z0-9_]{3,32}' : undefined"
          maxlength="32"
          :placeholder="register ? '3–32 位字母、数字或下划线' : '输入用户名'"
      /></label>
      <template v-if="register"
        ><label>姓名<input v-model.trim="realName" required maxlength="64" /></label>
        <div class="pair">
          <label>部门（选填）<input v-model.trim="department" maxlength="100" /></label
          ><label>电话（选填）<input v-model.trim="phone" maxlength="32" /></label></div
      ></template>
      <label
        >密码<input
          v-model="password"
          type="password"
          :autocomplete="register ? 'new-password' : 'current-password'"
          required
          minlength="8"
          maxlength="64"
          :placeholder="register ? '8–64 个字符' : '输入密码'"
      /></label>
      <label v-if="register"
        >确认密码<input
          v-model="confirmPassword"
          type="password"
          autocomplete="new-password"
          required
          minlength="8"
          maxlength="64"
          placeholder="再次输入密码"
      /></label>
      <button class="primary" :disabled="busy">
        {{ busy ? '请稍候…' : register ? '注册并登录' : '登录' }}<ArrowRight />
      </button>
      <RouterLink class="link" :to="register ? '/login' : '/register'">{{
        register ? '已有账号？返回登录' : '没有账号？注册上报人账号'
      }}</RouterLink>
    </form>
  </div>
</template>
