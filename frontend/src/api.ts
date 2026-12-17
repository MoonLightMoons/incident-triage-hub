import axios from 'axios'
import { ref, computed } from 'vue'
import { defineStore } from 'pinia'
import type { Asset, Page, Person } from './domain'

export const notice = ref('')
export const failed = ref(false)
let timer: number
export function tell(text: string, error = false) {
  clearTimeout(timer)
  notice.value = text
  failed.value = error
  timer = window.setTimeout(() => (notice.value = ''), error ? 8500 : 3500)
}
export function dismissNotice() {
  clearTimeout(timer)
  notice.value = ''
}

export interface FieldError {
  field: string
  message: string
}

export class ApiError extends Error {
  constructor(
    public code: number,
    msg: string,
    public fieldErrors: FieldError[] = [],
    public requestId?: string,
  ) {
    super(msg)
  }
}

function parseFieldErrors(raw: unknown): FieldError[] {
  if (Array.isArray(raw)) {
    return raw
      .map((item) => {
        if (item && typeof item === 'object') {
          const rec = item as Record<string, unknown>
          const message = typeof rec.message === 'string' ? rec.message.trim() : ''
          const field = typeof rec.field === 'string' ? rec.field.trim() : ''
          if (message) return { field, message }
        } else if (typeof item === 'string' && item.trim()) {
          return { field: '', message: item.trim() }
        }
        return null
      })
      .filter((x): x is FieldError => x !== null)
  }
  if (raw && typeof raw === 'object') {
    return Object.entries(raw as Record<string, unknown>)
      .map(([field, val]) => ({ field, message: typeof val === 'string' ? val.trim() : '' }))
      .filter((x) => x.message)
  }
  return []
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
  const body = data && typeof data === 'object' ? data : null
  if (body?.code === 200) return body.data
  const fieldErrors = parseFieldErrors(body?.data?.fieldErrors)
  const fields = fieldErrors.map((f) => f.message).join('，')
  const reason = fields || body?.message || '服务暂时不可用'
  if (
    token &&
    token === sessionStorage.getItem('access') &&
    [40101, 40301, 40302].includes(body?.code) &&
    path !== '/auth/profile'
  )
    window.dispatchEvent(new CustomEvent('session-change', { detail: body.code }))
  const reqId = typeof body?.requestId === 'string' ? body.requestId : undefined
  throw new ApiError(
    body?.code ?? 0,
    reason + (body?.code === 50000 ? '，请先核对操作结果' : '') + (reqId ? ' · ' + reqId : ''),
    fieldErrors,
    reqId,
  )
}

export async function loadAllAssets(params?: { status?: number }) {
  let page = 1
  const all: Asset[] = []
  while (true) {
    const p = await api<Page<Asset>>('/assets', 'GET', { ...params, size: 100, page: page++ })
    all.push(...p.items)
    if (!p.items.length || all.length >= p.total) break
  }
  return all
}

export function useTask() {
  const busy = ref(false)
  async function run(
    fn: () => Promise<unknown>,
    options?: { onError?: (err: unknown) => void; clearNotice?: boolean },
  ) {
    if (busy.value) return
    busy.value = true
    if (options?.clearNotice) dismissNotice()
    try {
      await fn()
    } catch (e) {
      if (options?.onError) {
        options.onError(e)
      } else {
        tell(e instanceof Error ? e.message : '操作失败', true)
      }
    } finally {
      busy.value = false
    }
  }
  return { busy, run }
}

export const useSession = defineStore('session', () => {
  const user = ref<Person>()
  const role = computed(() => user.value?.role)
  function clear() {
    sessionStorage.removeItem('access')
    user.value = undefined
  }
  async function profile() {
    const token = sessionStorage.getItem('access')
    const result = await api<Person>('/auth/profile')
    if (sessionStorage.getItem('access') === token) user.value = result
  }
  return { user, role, clear, profile }
})
