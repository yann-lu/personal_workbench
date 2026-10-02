import { createRouter, createWebHistory, RouterView } from 'vue-router'
import { defineComponent, h } from 'vue'
import { getToken } from '@/shared/lib/http'

const Outlet = defineComponent({ render: () => h(RouterView) })

export const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/features/auth/LoginPage.vue'),
      meta: { public: true },
    },
    {
      path: '/',
      component: () => import('@/features/shell/AppShell.vue'),
      children: [
        {
          path: '',
          name: 'home',
          component: () => import('@/features/shell/HomeRedirect.vue'),
        },
        {
          path: 'settings',
          name: 'settings',
          component: () => import('@/features/settings/SettingsPage.vue'),
        },
        {
          path: 'p/:projectId',
          component: () => import('@/features/project/ProjectPage.vue'),
          children: [
            { path: '', name: 'project', component: Outlet },
            { path: 'v/:viewId', name: 'project-view', component: Outlet },
            {
              path: 'task/:taskId',
              name: 'task-detail',
              component: () => import('@/features/task-editor/TaskDetailOverlay.vue'),
            },
          ],
        },
      ],
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/features/errors/NotFoundPage.vue'),
    },
  ],
  scrollBehavior() {
    return { top: 0 }
  },
})

router.beforeEach((to) => {
  if (to.meta.public) return true
  if (!getToken()) {
    return { path: '/login', query: to.fullPath !== '/' ? { redirect: to.fullPath } : undefined }
  }
  return true
})
