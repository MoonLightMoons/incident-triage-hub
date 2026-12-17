<script setup lang="ts">
import { ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ArrowRight, LogOut } from 'lucide-vue-next'
import { useSession, api, tell, useTask } from './api'
import { roles } from './domain'
const session = useSession(),
  router = useRouter(),
  path = useRoute().path
const register = path === '/register',
  profile = path === '/profile'
const username = ref(''),
  password = ref(''),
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
  run(async () => {
    if (new TextEncoder().encode(password.value).length > 72) throw Error('密码不能超过 72 字节')
    const body = { username: username.value, password: password.value }
    if (profile) {
      await api('/auth/password', 'PUT', { oldPassword: old.value, newPassword: password.value })
      logout()
      tell('密码已更新，请重新登录')
      return
    }
    if (register)
      await api('/auth/register', 'POST', {
        ...body,
        realName: realName.value,
        department: department.value,
        phone: phone.value,
      })
    const token = await api<{ accessToken: string }>('/auth/login', 'POST', body)
    sessionStorage.setItem('access', token.accessToken)
    await session.profile()
    await router.replace('/incidents')
  })
}
</script>
<template>
  <div :class="profile ? 'narrow' : 'auth'">
    <div v-if="!profile" class="brand"><img src="/mark.svg" alt="" />Triage Hub</div>
    <div v-if="profile && session.user" class="panel stack">
      <div class="row between">
        <h2>{{ session.user.realName }}</h2>
        <button class="minor" @click="logout"><LogOut />退出登录</button>
      </div>
      <p>{{ roles[session.user.role] }} · {{ session.user.username }}</p>
      <p>{{ session.user.department || '未填写部门' }} · {{ session.user.phone || '未填写电话' }}</p>
    </div>
    <form class="panel stack" @submit.prevent="submit">
      <h2>{{ profile ? '修改密码' : register ? '创建上报人账号' : '登录工作台' }}</h2>
      <label v-if="!profile"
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
      <label v-if="profile"
        >原密码<input v-model="old" type="password" autocomplete="current-password" required
      /></label>
      <label
        >{{ profile ? '新密码' : '密码'
        }}<input
          v-model="password"
          type="password"
          :autocomplete="profile || register ? 'new-password' : 'current-password'"
          required
          minlength="8"
          maxlength="64"
          :placeholder="profile || register ? '8–64 个字符' : '输入密码'"
      /></label>
      <button class="primary" :disabled="busy">
        {{ busy ? '请稍候…' : profile ? '保存密码' : register ? '注册并登录' : '登录' }}<ArrowRight />
      </button>
      <RouterLink v-if="!profile" class="link" :to="register ? '/login' : '/register'">{{
        register ? '返回登录' : '注册上报人账号'
      }}</RouterLink>
    </form>
  </div>
</template>
