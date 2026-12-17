import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { createRouter, createWebHistory } from 'vue-router'
import { useSession, tell } from './api'
import App from './App.vue'
import './style.css'
const account = () => import('./Account.vue')
const desk = () => import('./Workbench.vue')
const catalog = () => import('./Catalog.vue')
const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/login', component: account, meta: { public: true } },
    { path: '/register', component: account, meta: { public: true } },
    { path: '/profile', component: account },
    { path: '/assets', component: catalog },
    { path: '/users', component: catalog, meta: { role: 'ADMIN' } },
    { path: '/severity-rules', component: () => import('./Rules.vue') },
    { path: '/stats', component: () => import('./Stats.vue'), meta: { role: 'ADMIN' } },
    { path: '/incidents/new', component: () => import('./Create.vue'), meta: { role: 'REPORTER' } },
    { path: '/incidents/:id(\\d+)?', component: desk },
    { path: '/:pathMatch(.*)*', redirect: '/incidents' },
  ],
})
const app = createApp(App)
app.use(createPinia())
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
  if (!session.user && !to.meta.public) return '/login'
  if (session.user && (to.meta.public || (to.meta.role && to.meta.role !== session.role)))
    return '/incidents'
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
  await router.replace(session.user ? '/incidents' : '/login')
})
app.use(router).mount('#app')
