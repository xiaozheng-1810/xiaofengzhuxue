import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useSession } from './session'

export function useBusinessMenu() {
  const session = useSession()
  const router = useRouter()
  return computed(() => {
    const items = (session.actor?.menus ?? []).filter(menu => {
      const { permission, permissions } = router.resolve(menu.path).meta
      if (typeof permission === 'string') return session.canVisit(permission)
      return Array.isArray(permissions) && permissions.some(session.canVisit)
    }).map(({ path, label }) => ({ path, label }))
    if (session.can('center.settlement')) items.push({ path: '/reports', label: '业务台账与报表' })
    return items
  })
}
