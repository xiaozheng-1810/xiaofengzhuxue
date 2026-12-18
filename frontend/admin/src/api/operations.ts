import { downloadResource, request, type Page } from '@xiaofeng/api'
import { queryPath } from '@xiaofeng/api/recruitment'
import type { Policy, PolicyInput, Chunk, Rating } from '../../../shared/src/help'

export type Channel = 'REMOTE' | 'LOCAL'
export const channels = { REMOTE: '远程', LOCAL: '本地' }
export const statuses = { QUEUED: '排队中', RUNNING: '执行中', SUCCEEDED: '成功', FAILED: '失败', READY: '就绪' }
export interface Job {
  jobId: string
  status: Exclude<keyof typeof statuses, 'READY'>
  submittedAt: string
  finishedAt?: string
  message?: string
}
export interface Rebuild extends Job {
  channels: { channel: Channel; status: Job['status'] }[]
}
export interface QaLog {
  answerId: string
  accountId: string
  questionMasked: string
  answerMasked: string
  chunkIds: string[]
  outcome: string
  firstTokenMs?: number
  durationMs: number
  rating?: Rating
  createdAt: string
}
export interface Settings {
  enabled: boolean
  preferredChannel: Channel
  channels: { channel: Channel; enabled: boolean; available: boolean; reason?: string }[]
}
export interface Runtime {
  checkedAt: string
  services: { name: string; status: 'UP' | 'DEGRADED' | 'DOWN' }[]
  ai: Settings
}
export interface Backup {
  backupId: string
  status: 'QUEUED' | 'RUNNING' | 'READY' | 'FAILED'
  note?: string
  createdAt: string
  finishedAt?: string
}

const documents = '/admin/kb/documents'
const rebuilds = '/admin/kb/index-rebuilds'
const backups = '/admin/backups'
function list<T>(path: string, page: number, filters: Record<string, string> = {}) {
  return request<Page<T>>(queryPath(path, { page, pageSize: 10, ...filters }))
}
export const listPolicies = (page: number, filters: Record<string, string>) => list<Policy>(documents, page, filters)
export const listChunks = (id: string, page: number) => list<Chunk>(documents + '/' + encodeURIComponent(id) + '/chunks', page)
export const listLogs = (page: number, filters: Record<string, string>) => list<QaLog>('/admin/kb/qa-logs', page, filters)
export function upload(input: PolicyInput, file?: File) {
  const form = new FormData()
  const metadata = { ...input, originalUrl: input.originalUrl || undefined }
  form.append('metadata', new Blob([JSON.stringify(metadata)], { type: 'application/json' }))
  if (file) form.append('file', file)
  return request<Policy>(documents, { method: 'POST', form })
}
export function updatePolicy(id: string, status: Policy['status'], effectiveDate: string) {
  return request<Policy>(documents + '/' + encodeURIComponent(id), { method: 'PATCH', json: { status, effectiveDate } })
}
export const rebuild = (channels: Channel[]) => request<Rebuild>(rebuilds, { method: 'POST', json: { channels } })
export const getRebuild = (id: string) => request<Rebuild>(rebuilds + '/' + encodeURIComponent(id))
export const getRuntime = () => request<Runtime>('/admin/runtime/status')
export function saveSettings({ enabled, preferredChannel }: Settings) {
  return request<Settings>('/admin/ai/settings', { method: 'PUT', json: { enabled, preferredChannel } })
}
export const listBackups = (page: number, status: string) => list<Backup>(backups, page, { status })
export const createBackup = (note: string) => request<Backup>(backups, { method: 'POST', json: { note: note || undefined } })
export const downloadBackup = (id: string) => downloadResource(backups + '/' + encodeURIComponent(id) + '/file', 'backup-' + id + '.zip')
export function restore(id: string, reason: string) {
  return request<Job>(backups + '/' + encodeURIComponent(id) + '/restore', { method: 'POST', json: { reason } })
}
export const getRestore = (id: string) => request<Job>('/admin/restore-jobs/' + encodeURIComponent(id))
