import { createRouter, createWebHistory, RouteRecordRaw } from 'vue-router'
import { useUserStore } from '@/stores/user'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/Login.vue'),
    meta: { title: '登录', requiresAuth: false },
  },
  {
    path: '/register',
    name: 'Register',
    component: () => import('@/views/Register.vue'),
    meta: { title: '注册', requiresAuth: false },
  },
  {
    path: '/',
    name: 'Layout',
    component: () => import('@/layouts/MainLayout.vue'),
    redirect: '/home',
    children: [
      {
        path: 'home',
        name: 'Home',
        component: () => import('@/views/Home.vue'),
        meta: { title: '首页', requiresAuth: true },
      },
      {
        path: 'billing/usage',
        name: 'BillingUsage',
        component: () => import('@/views/billing/Usage.vue'),
        meta: { title: '用量上报', requiresAuth: true },
      },
      {
        path: 'billing/quota',
        name: 'BillingQuota',
        component: () => import('@/views/billing/Quota.vue'),
        meta: { title: '额度管理', requiresAuth: true },
      },
      {
        path: 'billing/dashboard',
        name: 'BillingDashboard',
        component: () => import('@/views/billing/Dashboard.vue'),
        meta: { title: '用量看板', requiresAuth: true },
      },
    ],
  },
  // 404 兜底路由
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    redirect: '/home',
  },
]

const router = createRouter({
  history: createWebHistory(),
  routes,
})

// 路由守卫
router.beforeEach((to, _from, next) => {
  const userStore = useUserStore()
  const token = userStore.getToken()
  const userInfo = userStore.getUserInfo()

  // 设置页面标题
  if (to.meta.title) {
    document.title = `${to.meta.title} - ai-billing`
  }

  // 登录/注册页面：单独处理，已登录跳首页，未登录直接放行
  if (to.name === 'Login' || to.name === 'Register') {
    if (token && userInfo) {
      next({ name: 'Home' })
    } else {
      next()
    }
    return
  }

  // 需要登录的页面：未登录跳登录页
  if (to.meta.requiresAuth !== false) {
    if (!token || !userInfo) {
      next({ name: 'Login', query: { redirect: to.fullPath } })
      return
    }
  }

  next()
})

export default router
