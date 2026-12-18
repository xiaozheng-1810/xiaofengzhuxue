import { ApiError, currentUser, signIn, signOut, type SessionUser } from '@xiaofeng/api'
import { defineStore } from 'pinia'
import { ref } from 'vue'

export const useSession = defineStore('session', () => {
  const actor = ref<SessionUser>()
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

  function landingPath() {
    if (can('dictionary.read')) return '/dictionaries/colleges'
    if (can('audit.read')) return '/audit-logs'
    const dashboard = dashboardPath()
    if (dashboard) return dashboard
    if (can('employer.qualification')) return '/qualification'
    if (can('center.knowledge')) return '/policy-documents'
    if (can('runtime.manage')) return '/runtime'
    return '/access'
  }

  return { actor, restore, login, logout, clear, can, dashboardPath, landingPath }
})
