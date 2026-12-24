import { createRouter, createWebHistory } from 'vue-router'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/',
      name: 'monitor-home',
      component: () => import('@/modules/monitor/views/MonitorHome.vue'),
    },
  ],
})

export default router
