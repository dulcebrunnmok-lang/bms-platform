import { createRouter, createWebHistory } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

import { resolveNavigation } from './guard'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/modules/auth/views/LoginView.vue'),
      meta: { public: true, title: '登录' },
    },
    {
      path: '/',
      component: () => import('@/components/AppLayout.vue'),
      children: [
        { path: '', redirect: { name: 'monitor' } },
        {
          path: 'monitor',
          name: 'monitor',
          component: () => import('@/modules/monitor/views/MonitorHome.vue'),
          meta: { title: '实时监控', permission: 'rt:value:read' },
        },
        {
          path: 'history',
          name: 'history',
          component: () => import('@/modules/monitor/views/HistoryView.vue'),
          meta: { title: '历史曲线', permission: 'rt:value:read' },
        },
        {
          path: 'alarms',
          name: 'alarms',
          component: () => import('@/modules/alarm/views/AlarmCenterView.vue'),
          meta: { title: '活动告警', permission: 'alm:alarm:read' },
        },
        {
          path: 'alarms/history',
          name: 'alarm-history',
          component: () => import('@/modules/alarm/views/AlarmHistoryView.vue'),
          meta: { title: '历史告警', permission: 'alm:alarm:read' },
        },
        {
          path: 'graphics',
          name: 'graphics',
          component: () => import('@/modules/graphic/views/GraphicListView.vue'),
          meta: { title: '组态画面', permission: 'gfx:graphic:read' },
        },
        {
          path: 'graphics/:id/runtime',
          name: 'graphic-runtime',
          component: () => import('@/modules/graphic/views/GraphicRuntimeView.vue'),
          meta: { title: '组态运行态', permission: 'gfx:graphic:read' },
        },
        {
          path: 'graphics/:id/edit',
          name: 'graphic-editor',
          component: () => import('@/modules/graphic/views/GraphicEditorView.vue'),
          meta: { title: '组态编辑器', permission: 'gfx:graphic:write' },
        },
        {
          path: 'graphics/:id/floor-plan',
          name: 'graphic-floor-plan',
          component: () => import('@/modules/graphic/views/GraphicFloorPlanView.vue'),
          meta: { title: '楼层平面图', permission: 'gfx:graphic:read' },
        },
        {
          path: 'energy',
          name: 'energy-overview',
          component: () => import('@/modules/energy/views/EnergyOverviewView.vue'),
          meta: { title: '能耗总览', permission: 'nrg:summary:read' },
        },
        {
          path: 'energy/analysis',
          name: 'energy-analysis',
          component: () => import('@/modules/energy/views/EnergyAnalysisView.vue'),
          meta: { title: '分项与排名', permission: 'nrg:summary:read' },
        },
        {
          path: 'energy/meters',
          name: 'energy-meters',
          component: () => import('@/modules/energy/views/MeterTopologyView.vue'),
          meta: { title: '计量拓扑与日结算', permission: 'nrg:settlement:read' },
        },
        {
          path: 'strategy',
          name: 'strategy',
          component: () => import('@/modules/strategy/views/StrategyView.vue'),
          meta: { title: '策略联动', permission: 'strategy:schedule:read' },
        },
        {
          path: 'reports',
          name: 'reports',
          component: () => import('@/modules/report/views/ReportView.vue'),
          meta: { title: '报表', permission: 'rpt:report:read' },
        },
        {
          path: 'ops',
          name: 'ops',
          component: () => import('@/modules/ops/views/OpsView.vue'),
          meta: { title: '系统运维', permission: 'ops:gateway:read' },
        },
        {
          path: 'forbidden',
          name: 'forbidden',
          component: () => import('@/modules/system/views/ForbiddenView.vue'),
          meta: { title: '无权访问' },
        },
      ],
    },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

router.beforeEach((to) => resolveNavigation(to, useAuthStore()))

router.afterEach((to) => {
  const title = typeof to.meta.title === 'string' ? to.meta.title : ''
  document.title = title === '' ? 'BMS Platform' : `${title} · BMS Platform`
})

export default router
