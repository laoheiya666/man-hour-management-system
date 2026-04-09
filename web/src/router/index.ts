import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import type { Role } from '@/stores/auth'
import { mandatoryCheck } from '@/api/announcements'

const routes: RouteRecordRaw[] = [
  { path: '/', redirect: '/login' },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/auth/Login.vue'),
    meta: { public: true, title: '登录' },
  },
  {
    path: '/register',
    name: 'register',
    component: () => import('@/views/auth/Register.vue'),
    meta: { public: true, title: '注册' },
  },
  {
    path: '/mandatory-announcements',
    name: 'mandatory-announcements',
    component: () => import('@/views/MandatoryAnnouncements.vue'),
    meta: { requiresAuth: true, title: '必读公告' },
  },
  {
    path: '/admin',
    component: () => import('@/layouts/AdminLayout.vue'),
    meta: { requiresAuth: true, roles: ['ADMIN'] as Role[] },
    children: [
      { path: '', redirect: '/admin/dashboard' },
      {
        path: 'dashboard',
        name: 'admin-dashboard',
        component: () => import('@/views/admin/Dashboard.vue'),
        meta: { title: '控制台' },
      },
      {
        path: 'projects',
        name: 'admin-projects',
        component: () => import('@/views/admin/Projects.vue'),
        meta: { title: '项目' },
      },
      {
        path: 'project-categories',
        name: 'admin-project-categories',
        component: () => import('@/views/admin/ProjectCategories.vue'),
        meta: { title: '项目分类' },
      },
      {
        path: 'tasks',
        name: 'admin-tasks',
        component: () => import('@/views/admin/Tasks.vue'),
        meta: { title: '任务' },
      },
      {
        path: 'task/:id',
        name: 'admin-task-inspect',
        component: () => import('@/views/admin/AdminTaskInspect.vue'),
        meta: { title: '任务详情' },
      },
      {
        path: 'users',
        name: 'admin-users',
        component: () => import('@/views/admin/Users.vue'),
        meta: { title: '用户' },
      },
      {
        path: 'profile',
        name: 'admin-profile',
        component: () => import('@/views/admin/AdminProfile.vue'),
        meta: { title: '个人资料' },
      },
      {
        path: 'work-hours',
        component: () => import('@/views/admin/WorkHoursShell.vue'),
        redirect: { name: 'admin-work-hour-records' },
        meta: { title: '工时' },
        children: [
          {
            path: 'records',
            name: 'admin-work-hour-records',
            component: () => import('@/views/admin/AdminWorkHourRecords.vue'),
            meta: { title: '工时记录' },
          },
          {
            path: 'adjustments',
            name: 'admin-work-hour-adjustments',
            component: () => import('@/views/admin/AdminWorkHourNegotiationCenter.vue'),
            meta: { title: '工时协商中心' },
          },
        ],
      },
      {
        path: 'announcements',
        component: () => import('@/views/admin/AdminAnnouncementShell.vue'),
        redirect: '/admin/announcements/publish',
        meta: { title: '公告' },
        children: [
          {
            path: 'publish',
            name: 'admin-announcements-publish',
            component: () => import('@/views/admin/AdminAnnouncementPublish.vue'),
            meta: { title: '新增公告' },
          },
          {
            path: 'list',
            name: 'admin-announcements-list',
            component: () => import('@/views/admin/AdminAnnouncementList.vue'),
            meta: { title: '公告列表' },
          },
        ],
      },
      {
        path: 'forum/post/:id',
        name: 'admin-forum-post',
        component: () => import('@/views/ForumPostDetail.vue'),
        meta: { title: '帖子详情' },
      },
      {
        path: 'forum',
        name: 'admin-forum',
        component: () => import('@/views/admin/Forum.vue'),
        meta: { title: '论坛' },
      },
      {
        path: 'notifications',
        name: 'admin-notifications',
        component: () => import('@/views/admin/Notifications.vue'),
        meta: { title: '通知' },
      },
      {
        path: 'level-settings',
        name: 'admin-level-settings',
        component: () => import('@/views/admin/LevelSettings.vue'),
        meta: { title: '等级 / 设置' },
      },
      {
        path: 'system-settings',
        name: 'admin-system-settings',
        component: () => import('@/views/admin/SystemSettings.vue'),
        meta: { title: '系统设置' },
      },
      {
        path: 'data-screen',
        redirect: { name: 'admin-dashboard', query: { tab: 'screen' } },
      },
    ],
  },
  {
    path: '/employee',
    component: () => import('@/layouts/EmployeeLayout.vue'),
    meta: { requiresAuth: true, roles: ['USER'] as Role[] },
    children: [
      { path: '', redirect: '/employee/dashboard' },
      {
        path: 'dashboard',
        name: 'employee-dashboard',
        component: () => import('@/views/employee/Dashboard.vue'),
        meta: { title: '工作台' },
      },
      {
        path: 'my-tasks',
        name: 'employee-my-tasks',
        component: () => import('@/views/employee/MyTasks.vue'),
        meta: { title: '我的任务' },
      },
      {
        path: 'submit',
        name: 'employee-submit',
        redirect: { name: 'employee-work-hour-negotiation' },
      },
      {
        path: 'work-hour-records',
        name: 'employee-work-hour-records',
        component: () => import('@/views/employee/WorkHourRecords.vue'),
        meta: { title: '工时记录' },
      },
      {
        path: 'work-hour-negotiation',
        name: 'employee-work-hour-negotiation',
        component: () => import('@/views/employee/EmployeeWorkHourNegotiation.vue'),
        meta: { title: '工时协商中心' },
      },
      {
        path: 'announcements',
        name: 'employee-announcements',
        component: () => import('@/views/employee/Announcements.vue'),
        meta: { title: '公告' },
      },
      {
        path: 'forum/post/:id',
        name: 'employee-forum-post',
        component: () => import('@/views/ForumPostDetail.vue'),
        meta: { title: '帖子详情' },
      },
      {
        path: 'forum',
        name: 'employee-forum',
        component: () => import('@/views/employee/Forum.vue'),
        meta: { title: '论坛' },
      },
      {
        path: 'task/:id',
        name: 'employee-task-detail',
        component: () => import('@/views/employee/TaskDetail.vue'),
        meta: { title: '任务详情' },
      },
      {
        path: 'notifications',
        name: 'employee-notifications',
        component: () => import('@/views/employee/Notifications.vue'),
        meta: { title: '通知' },
      },
      {
        path: 'profile',
        name: 'employee-profile',
        component: () => import('@/views/employee/Profile.vue'),
        meta: { title: '个人资料' },
      },
    ],
  },
  { path: '/:pathMatch(.*)*', redirect: '/login' },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

router.beforeEach(async (to, _from, next) => {
  const auth = useAuthStore()
  auth.hydrateFromStorage()

  const isPublic = to.meta.public === true
  const allowedRoles = (to.meta.roles as Role[] | undefined) ?? null

  if (auth.isAuthenticated && !auth.user) {
    await auth.fetchMe()
  }

  if (isPublic) {
    if (auth.isAuthenticated && auth.user && (to.name === 'login' || to.name === 'register')) {
      const r = auth.user.role === 'ADMIN' ? '/admin/dashboard' : '/employee/dashboard'
      return next(r)
    }
    return next()
  }

  if (!auth.isAuthenticated) {
    return next({ path: '/login', query: { redirect: to.fullPath } })
  }

  if (!auth.user) {
    await auth.fetchMe()
  }

  const role = auth.user?.role as Role | undefined
  if (!role) {
    auth.clearSession()
    return next({ path: '/login', query: { redirect: to.fullPath } })
  }

  if (to.name === 'mandatory-announcements' && role === 'ADMIN') {
    return next('/admin/dashboard')
  }

  if (role !== 'ADMIN' && to.name !== 'mandatory-announcements') {
    try {
      const check = await mandatoryCheck()
      if (check?.mustRead === true) {
        return next({ name: 'mandatory-announcements', query: { redirect: to.fullPath } })
      }
    } catch {
      /* 网络异常时不阻断导航 */
    }
  }

  if (to.path.startsWith('/admin') && role !== 'ADMIN') {
    return next('/employee/dashboard')
  }
  if (to.path.startsWith('/employee') && role === 'ADMIN') {
    return next('/admin/dashboard')
  }

  if (allowedRoles && !allowedRoles.includes(role)) {
    return next(role === 'ADMIN' ? '/admin/dashboard' : '/employee/dashboard')
  }

  next()
})

export default router
