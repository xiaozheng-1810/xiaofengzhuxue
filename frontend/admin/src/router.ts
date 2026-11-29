import type { Pinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import { useSession } from './session'

export function createAppRouter(pinia: Pinia) {
  const session = useSession(pinia)
  const router = createRouter({
    history: createWebHistory(import.meta.env.BASE_URL),
    routes: [
      { path: '/login', component: () => import('./views/LoginView.vue') },
      { path: '/register-employer', component: () => import('./views/EmployerRegistrationView.vue') },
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
          {
            path: 'qualifications',
            component: () => import('./views/QualificationReviewView.vue'),
            meta: { permission: 'center.qualification' },
          },
          {
            path: 'qualification',
            component: () => import('./views/EmployerQualificationView.vue'),
            meta: { permission: 'employer.qualification' },
          },
          { path: 'access', component: () => import('./views/AccessView.vue') },
          { path: 'locations', component: () => import('./views/RecruitmentReferenceView.vue'), meta: { permission: 'dictionary.read' } },
          { path: 'business-rules', component: () => import('./views/BusinessRulesView.vue'), meta: { permission: 'center.rules' } },
          { path: 'posts', component: () => import('./views/EmployerPostsView.vue'), meta: { permission: 'employer.recruitment' } },
          { path: 'post-reviews', component: () => import('./views/PostReviewsView.vue'), meta: { permission: 'center.recruitment' } },
          { path: 'attendance', component: () => import('./views/AttendanceView.vue'), meta: { permission: 'employer.attendance' } },
          { path: 'work-hours', component: () => import('./views/WorkHoursView.vue'), meta: { permissions: ['center.work-hours', 'employer.work-hours'] } },
          { path: 'settlements', component: () => import('./views/SettlementView.vue'), meta: { permissions: ['center.settlement', 'employer.settlement'] } },
          { path: 'messages', component: () => import('./views/MessagesView.vue') },
        ],
      },
      { path: '/:pathMatch(.*)*', redirect: '/' },
    ],
  })

  router.beforeEach(async (to) => {
    await session.restore()
    if (to.path === '/register-employer') return session.actor ? session.landingPath() : true
    if (to.path === '/login') return session.actor ? session.landingPath() : true
    if (!session.actor) return '/login'
    if (typeof to.meta.permission === 'string' && !session.can(to.meta.permission)) return '/access'
    if (Array.isArray(to.meta.permissions) && !to.meta.permissions.some(permission => typeof permission === 'string' && session.can(permission))) return '/access'
    return true
  })
  return router
}
