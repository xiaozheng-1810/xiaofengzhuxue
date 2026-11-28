import type { Pinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import { useSession } from './session'

export function createAppRouter(pinia: Pinia) {
  const session = useSession(pinia)
  const router = createRouter({
    history: createWebHistory(import.meta.env.BASE_URL),
    routes: [
      { path: '/login', component: () => import('./views/LoginView.vue') },
      {
        path: '/',
        component: () => import('./views/AdminLayout.vue'),
        children: [
          { path: '', redirect: () => session.landingPath() },
          {
            path: 'dictionaries/colleges',
            component: () => import('./views/CollegeView.vue'),
            meta: { permission: 'dictionary.read' },
          },
          {
            path: 'audit-logs',
            component: () => import('./views/AuditView.vue'),
            meta: { permission: 'audit.read' },
          },
          { path: 'access', component: () => import('./views/AccessView.vue') },
        ],
      },
      { path: '/:pathMatch(.*)*', redirect: '/' },
    ],
  })

  router.beforeEach(async (to) => {
    await session.restore()
    if (to.path === '/login') return session.actor ? session.landingPath() : true
    if (!session.actor) return '/login'
    if (typeof to.meta.permission === 'string' && !session.can(to.meta.permission)) return '/access'
    return true
  })
  return router
}
