export const roles = { ADMIN: '管理员', ANALYST: '评估师', REPORTER: '上报人' }
export type Role = keyof typeof roles
export const states = {
  PENDING_TRIAGE: '待分诊',
  TRIAGED: '已定级',
  IN_PROGRESS: '处置中',
  PENDING_VERIFY: '待验证',
  RESOLVED: '待归档',
  CLOSED: '已归档',
  CANCELLED: '已撤回',
  REJECTED: '已驳回',
}
export type State = keyof typeof states
export const levels = ['P0', 'P1', 'P2', 'P3']
export const actions = { DIAGNOSE: '排查', MITIGATE: '缓解', REPAIR: '修复', NOTIFY: '通知' }
export interface Page<T> {
  items: T[]
  total: number
  page: number
  size: number
}
export interface Person {
  id: number
  realName: string
  username: string
  status: number
  role: Role
  department?: string
  phone?: string
}
export interface Asset {
  id: number
  assetCode: string
  assetName: string
  category: string
  criticality: number
  ownerName?: string
  status: number
  slaResponseMin: number
}
export interface Rule {
  id: number
  severityCode: string
  severityName: string
  scoreMin: number
  scoreMax: number
  slaResolveHours: number
  aiPromptHint?: string
}
export interface Suggestion {
  engineType: string
  modelName: string | null
  impactScore: number
  suggestedSeverity: string
  affectedScope: string
  rootCauseGuess: string
  mitigationSteps: string
  latencyMs: number
}
export interface Assessment extends Suggestion {
  id: number
  createdAt: string
  isAdopted: boolean
}
export interface Ticket {
  id: number
  incidentNo: string
  assetId: number
  assigneeId: number | null
  reporterId: number
  title: string
  status: State
  version: number
  createdAt: string
  occurredAt: string
  aiSeverity: string | null
  impactScore: number | null
  finalSeverity: string | null
}
export interface Detail extends Ticket {
  description: string
  asset: Asset
  reporter: Person
  assignee: Person | null
  referenceAssessmentId: number | null
  triageReason?: string
  assessments: Page<Assessment>
}
export interface Entry {
  id: number
  entryType: 'STATUS' | 'ACTION'
  operatorName: string
  createdAt: string
  fromStatus: State | null
  toStatus: State
  remark?: string
  actionType: keyof typeof actions
  actionDetail: string
  costMinutes?: number
  verifyMethod?: string
  expectedResult?: string
}
export const zone = Intl.DateTimeFormat().resolvedOptions().timeZone
export function date(v: string) {
  return new Date(v).toLocaleString('zh-CN', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  })
}
export function windowParams(from: string, to: string) {
  if (!from && !to) return {}
  if (!from || !to || new Date(from) >= new Date(to)) throw Error('请选择完整时间范围，起点须早于终点')
  return { createdFrom: new Date(from).toISOString(), createdTo: new Date(to).toISOString() }
}
