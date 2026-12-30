import { ApiError, currentUser, signIn, signOut, type SessionUser } from '@xiaofeng/api'
import { defineStore } from 'pinia'
import { computed, ref } from 'vue'

const roleNames: Record<string, string> = {
  CENTER: '资助管理中心', EMPLOYER: '用工方', ADMIN: '系统管理员', STUDENT: '学生',
}

export const useSession = defineStore('session', () => {
  const actor = ref<SessionUser>()
  const loginName = ref('')
  const roleName = computed(() => actor.value?.roles.map(role => roleNames[role] ?? role).join('、'))
  const preferences = ref({ compact: false, reducedMotion: false, mask: false })
  let restored = false

  async function restore() {
    if (restored) return
    try {
      actor.value = (await currentUser()).data
      restored = true
    } catch (error) {
      if (error instanceof ApiError && error.code === 'UNAUTHENTICATED') clear()
    }
  }

  async function login(username: string, password: string) {
    actor.value = await signIn(username, password)
    loginName.value = username
    restored = true
  }

  async function logout() {
    try {
      await signOut()
    } catch (error) {
      if (!(error instanceof ApiError) || error.code !== 'UNAUTHENTICATED') throw error
    }
    clear()
  }

  function clear() {
    actor.value = undefined
    loginName.value = ''
    preferences.value = { compact: false, reducedMotion: false, mask: false }
    restored = true
  }

  function can(permission: string) {
    const identity = actor.value
    if (!identity?.permissions.includes(permission)) return false
    const role = permission.startsWith('center.') ? 'CENTER'
      : permission.startsWith('employer.') ? 'EMPLOYER' : 'ADMIN'
    return identity.roles.includes(role)
  }

  function dashboardPath() {
    if (['center.qualification', 'center.recruitment', 'center.work-hours', 'center.settlement'].some(can)) return '/center-dashboard'
    if (actor.value?.qualificationStatus === 'APPROVED' && can('employer.recruitment')) return '/employer-dashboard'
    return ''
  }

  function canVisit(permission: string) {
    return can(permission) && (!permission.startsWith('employer.') ||
      permission === 'employer.qualification' || actor.value?.qualificationStatus === 'APPROVED')
  }

  function landingPath() {
    if (can('dictionary.read')) return '/dictionaries/colleges'
    if (can('audit.read')) return '/audit-logs'
    const dashboard = dashboardPath()
    if (dashboard) return dashboard
    if (can('employer.qualification')) return '/qualification'
    if (can('center.knowledge')) return '/policy-documents'
    if (can('center.rules')) return '/business-rules'
    if (canVisit('employer.attendance')) return '/attendance'
    if (canVisit('employer.work-hours')) return '/work-hours'
    if (canVisit('employer.settlement')) return '/settlements'
    if (can('runtime.manage')) return '/runtime'
    return '/access'
  }

  return { actor, loginName, roleName, preferences, restore, login, logout, clear, can, canVisit, dashboardPath, landingPath }
})
