import axios from 'axios'
import { ref, computed } from 'vue'
import { defineStore } from 'pinia'
import type { Person } from './domain'

export const notice = ref('')
export const failed = ref(false)
let timer: number
export function tell(text: string, error = false) {
  clearTimeout(timer)
  notice.value = text
  failed.value = error
  timer = window.setTimeout(() => (notice.value = ''), error ? 8500 : 3000)
}
export class ApiError extends Error {
  constructor(
    public code: number,
    msg: string,
  ) {
    super(msg)
  }
}
const client = axios.create({ baseURL: '/api', timeout: 25000, validateStatus: () => true })
export async function api<T = void>(path: string, method = 'GET', payload?: object): Promise<T> {
  const token = sessionStorage.getItem('access')
  const { data } = await client
    .request({
      url: path,
      method,
      headers: token ? { Authorization: 'Bearer ' + token } : {},
      ...(method === 'GET' ? { params: payload } : { data: payload }),
    })
    .catch(() => {
      throw Error(method === 'GET' ? '连接失败，请重新加载' : '未确认操作结果，请先刷新核对')
    })
  if (data?.code === 200) return data.data
  const fields = Object.values(data?.data?.fieldErrors ?? {}).join('，')
  const reason = fields || data?.message || '服务暂时不可用'
  if (
    token &&
    token === sessionStorage.getItem('access') &&
    [40101, 40301, 40302].includes(data?.code) &&
    path !== '/auth/profile'
  )
    window.dispatchEvent(new CustomEvent('session-change', { detail: data.code }))
  throw new ApiError(
    data?.code,
    reason +
      (data.code === 50000 ? '，请先核对操作结果' : '') +
      (data.requestId ? ' · ' + data.requestId : ''),
  )
}
export function useTask() {
  const busy = ref(false)
  async function run(fn: () => Promise<unknown>) {
    if (busy.value) return
    busy.value = true
    notice.value = ''
    try {
      await fn()
    } catch (e) {
      tell(e instanceof Error ? e.message : '操作失败', true)
    } finally {
      busy.value = false
    }
  }
  return { busy, run }
}
export const useSession = defineStore('session', () => {
  const user = ref<Person>()
  const role = computed(() => user.value?.role)
  const focus = ref(localStorage.getItem('layout') === 'focus')
  function layout(value: boolean) {
    focus.value = value
    localStorage.setItem('layout', value ? 'focus' : 'wide')
  }
  function clear() {
    sessionStorage.removeItem('access')
    user.value = undefined
  }
  async function profile() {
    const token = sessionStorage.getItem('access')
    const result = await api<Person>('/auth/profile')
    if (sessionStorage.getItem('access') === token) user.value = result
  }
  return { user, role, focus, layout, clear, profile }
})
