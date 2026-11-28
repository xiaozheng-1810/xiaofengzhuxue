import { request, type DictionaryItem, type Page } from '@xiaofeng/api'

const path = '/admin/dictionaries/colleges'

export interface CollegeFilters {
  page: number
  pageSize: number
  keyword: string
  active: boolean | undefined
}

export function listColleges(filters: CollegeFilters) {
  const query = new URLSearchParams({
    page: String(filters.page),
    pageSize: String(filters.pageSize),
  })
  if (filters.keyword) query.set('keyword', filters.keyword)
  if (filters.active !== undefined) query.set('active', String(filters.active))
  return request<Page<DictionaryItem>>(path + '?' + query)
}

export function createCollege(code: string, name: string) {
  return request<DictionaryItem>(path, { method: 'POST', json: { code, name } })
}

export function updateCollege(itemId: string, changes: { name?: string; active?: boolean }) {
  return request<DictionaryItem>(path + '/' + encodeURIComponent(itemId), { method: 'PATCH', json: changes })
}
