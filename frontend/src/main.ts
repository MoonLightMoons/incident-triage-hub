import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import { useSession, tell } from './api'
import { safeRedirect } from './domain'
import App from './App.vue'
import './style.css'

const account = () => import('./Account.vue')
const desk = () => import('./Workbench.vue')
const catalog = () => import('./Catalog.vue')

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: account, meta: { public: true, title: '登录' } },
    { path: '/register', component: account, meta: { public: true, title: '注册账号' } },
    { path: '/profile', component: account, meta: { title: '个人中心' } },
    { path: '/assets', component: catalog, meta: { title: '资产目录' } },
    { path: '/users', component: catalog, meta: { role: 'ADMIN', title: '用户管理' } },
    { path: '/severity-rules', component: () => import('./Rules.vue'), meta: { title: '分级规则' } },
    { path: '/stats', component: () => import('./Stats.vue'), meta: { role: 'ADMIN', title: '统计报表' } },
    {
      path: '/incidents/new',
      component: () => import('./Create.vue'),
      meta: { role: 'REPORTER', title: '上报事件' },
    },
    { path: '/incidents/:id(\\d+)?', component: desk, meta: { title: '工单工作台' } },
    { path: '/:pathMatch(.*)*', redirect: '/incidents' },
  ],
})

const app = createApp(App)
app.use(createPinia())
app.config.errorHandler = (err) => {
  tell(err instanceof Error ? err.message : '页面渲染异常，请刷新重试', true)
}

const session = useSession()
router.beforeEach(async (to) => {
  if (!session.user && sessionStorage.getItem('access')) {
    try {
      await session.profile()
    } catch {
      session.clear()
      tell('请重新登录', true)
    }
  }
  if (!session.user && !to.meta.public) {
    return {
      path: '/login',
      query: to.fullPath && to.fullPath !== '/incidents' ? { redirect: to.fullPath } : undefined,
    }
  }
  if (session.user && to.meta.public) {
    return safeRedirect(to.query.redirect)
  }
  if (session.user && to.meta.role && to.meta.role !== session.role) {
    return '/incidents'
  }
})

router.afterEach((to) => {
  const name = typeof to.meta.title === 'string' ? to.meta.title : ''
  document.title = name ? `${name} - 事件分诊中心` : '事件分诊中心'
})

window.addEventListener('session-change', async (e) => {
  const code = (e as CustomEvent).detail
  if (code === 40101) session.clear()
  else
    try {
      await session.profile()
    } catch {
      session.clear()
    }
  if (!session.user) {
    const current = router.currentRoute.value.fullPath
    await router.replace({
      path: '/login',
      query: current && !current.startsWith('/login') ? { redirect: current } : undefined,
    })
  } else if (router.currentRoute.value.path !== '/incidents') {
    await router.replace('/incidents')
  }
})

app.use(router).mount('#app')
