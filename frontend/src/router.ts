import { createRouter, createWebHistory, type Router } from 'vue-router'
import type { AuthService } from '@/auth/auth'

declare module 'vue-router' {
  interface RouteMeta {
    requiresAuth?: boolean
    title?: string
  }
}

export function createAppRouter(auth: AuthService, history = createWebHistory()): Router {
  const router = createRouter({
    history,
    routes: [
      { path: '/', name: 'home', component: () => import('@/views/HomeView.vue'), meta: { title: 'Welcome' } },
      {
        path: '/account',
        name: 'account',
        component: () => import('@/views/AccountView.vue'),
        meta: { requiresAuth: true, title: 'My account' },
      },
      {
        path: '/account/charter',
        name: 'charter',
        component: () => import('@/views/CharterView.vue'),
        meta: { requiresAuth: true, title: 'Choose your Charter' },
      },
      {
        path: '/collection',
        name: 'collection',
        component: () => import('@/views/CollectionView.vue'),
        meta: { requiresAuth: true, title: 'My collection' },
      },
      {
        path: '/team',
        name: 'team',
        component: () => import('@/views/TeamView.vue'),
        meta: { requiresAuth: true, title: 'My team' },
      },
      { path: '/auth/callback', name: 'auth-callback', component: () => import('@/views/AuthCallbackView.vue') },
      { path: '/auth/silent', name: 'auth-silent', component: () => import('@/views/AuthSilentView.vue') },
      {
        path: '/:pathMatch(.*)*',
        name: 'not-found',
        component: () => import('@/views/NotFoundView.vue'),
        meta: { title: 'Page not found' },
      },
    ],
  })

  router.beforeEach((to) => {
    if (to.meta.requiresAuth && !auth.user.value) {
      return { name: 'home', query: { returnTo: to.fullPath } }
    }
    return true
  })

  router.afterEach((to) => {
    document.title = to.meta.title ? `${to.meta.title} · Hollow Parley` : 'Hollow Parley'
  })

  return router
}
