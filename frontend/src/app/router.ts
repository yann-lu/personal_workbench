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
          component: () => import('@/features/home/TodayHub.vue'),
        },
        {
          path: 'work',
          name: 'work',
          component: () => import('@/features/work/WorkPage.vue'),
        },
        {
          path: 'knowledge',
          name: 'knowledge',
          component: () => import('@/features/knowledge/KnowledgePage.vue'),
        },
        {
          path: 'learning',
          name: 'learning',
          component: () => import('@/features/learning/LearningPage.vue'),
        },
        {
          path: 'toolbox',
          name: 'toolbox',
          component: () => import('@/features/toolbox/ToolboxPage.vue'),
        },
        {
          path: 'settings',
          name: 'settings',
          component: () => import('@/features/settings/SettingsPage.vue'),
        },
        {
          path: 'today',
          name: 'today',
          component: () => import('@/features/today/TodayPage.vue'),
        },
        {
          path: 'inbox',
          name: 'inbox',
          redirect: { path: '/today', query: { filter: 'unscheduled' } },
        },
        {
          path: 'capabilities',
          name: 'capabilities',
          component: () => import('@/features/capabilities/CapabilitiesPage.vue'),
        },
        {
          path: 'requirements/:taskId?',
          name: 'requirements',
          component: () => import('@/features/workbench/RequirementsPage.vue'),
        },
        { path: 'issues', name: 'issues', component: () => import('@/features/workbench/IssuesPage.vue') },
        {
          path: 'assistant',
          name: 'assistant',
          component: () => import('@/features/workbench/TraceBotPage.vue'),
        },
        {
          path: 'steward',
          name: 'steward',
          component: () => import('@/features/steward/StewardPage.vue'),
        },
        {
          path: 'issues/:id/trace',
          name: 'tracebot',
          redirect: (to) => ({
            name: 'assistant',
            query: { issue: String(to.params.id || '') },
          }),
        },
        {
          path: 'issues/:id',
          name: 'issue-detail',
          component: () => import('@/features/workbench/IssueDetailPage.vue'),
        },
        {
          path: 'resources',
          name: 'resources',
          redirect: (to) => ({
            name: 'knowledge',
            query: { ...to.query, view: 'resources' },
          }),
        },
        { path: 'local-library', name: 'local-library', component: () => import('@/features/workbench/LocalLibraryPage.vue') },
        { path: 'search', name: 'search', component: () => import('@/features/workbench/UnifiedSearchPage.vue') },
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
