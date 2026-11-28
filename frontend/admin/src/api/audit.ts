import { request, type Page } from '@xiaofeng/api'

export interface AuditLog {
  logId: string
  operatorId: string | null
  action: string
  targetType: string
  targetId?: string
  result: string
  reason?: string
  occurredAt: string
  traceId: string
}

export interface AuditFilters {
  operatorId: string
  action: string
  traceId: string
  from: string
  to: string
}

export function listAuditLogs(page: number, pageSize: number, filters: AuditFilters) {
  const search = new URLSearchParams({ page: String(page), pageSize: String(pageSize) })
  for (const [key, value] of Object.entries(filters)) {
    if (value) search.set(key, value)
  }
  return request<Page<AuditLog>>('/admin/audit-logs?' + search)
}
