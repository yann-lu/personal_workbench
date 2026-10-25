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
          component: () => import('@/features/home/WorkbenchHome.vue'),
        },
        {
          path: 'settings',
          name: 'settings',
          component: () => import('@/features/settings/SettingsPage.vue'),
        },
        {
          path: 'pomodoro',
          name: 'pomodoro',
          component: () => import('@/features/pomodoro/PomodoroPage.vue'),
        },
        {
          path: 'wheel',
          name: 'wheel',
          component: () => import('@/features/wheel/WheelPage.vue'),
        },
        {
          path: 'today',
          name: 'today',
          component: () => import('@/features/today/TodayPage.vue'),
        },
        {
          path: 'inbox',
          name: 'inbox',
          component: () => import('@/features/inbox/InboxPage.vue'),
        },
        {
          path: 'journal',
          name: 'journal',
          component: () => import('@/features/journal/JournalPage.vue'),
        },
        {
          path: 'habits',
          name: 'habits',
          component: () => import('@/features/habits/HabitsPage.vue'),
        },
        {
          path: 'problems',
          name: 'problems',
          component: () => import('@/features/problems/ProblemsPage.vue'),
        },
        {
          path: 'jobs',
          name: 'jobs',
          component: () => import('@/features/jobs/JobsPage.vue'),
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
