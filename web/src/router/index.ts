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
          path: 'alarms/rules',
          name: 'alarm-rules',
          component: () => import('@/modules/alarm/views/AlarmRulesView.vue'),
          meta: { title: '告警规则', permission: 'alm:rule:read' },
        },
        {
          path: 'alarms/notify',
          name: 'alarm-notify',
          component: () => import('@/modules/alarm/views/NotifyPoliciesView.vue'),
          meta: { title: '通知策略', permission: 'alm:notify:read' },
        },
        {
          path: 'visual',
          name: 'visual-overview',
          component: () => import('@/modules/visual/views/VisualOverviewView.vue'),
          meta: { title: '可视化总览', permission: 'gfx:graphic:read' },
        },
        {
          path: 'visual/equipment',
          name: 'visual-equipment',
          component: () => import('@/modules/visual/views/EquipmentModelsView.vue'),
          meta: { title: '设备三维模型', permission: 'gfx:graphic:read' },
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
          path: 'energy/tariffs',
          name: 'energy-tariffs',
          component: () => import('@/modules/energy/views/TariffBillsView.vue'),
          meta: { title: '费率与账单', permission: 'nrg:tariff:read' },
        },
        {
          path: 'ai/anomalies',
          name: 'ai-anomalies',
          component: () => import('@/modules/ai/views/AiAnomaliesView.vue'),
          meta: { title: 'AI 能耗异常', permission: 'ai:anomaly:read' },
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
          path: 'assets',
          name: 'assets',
          component: () => import('@/modules/asset/views/AssetsView.vue'),
          meta: { title: '资产与点位', permission: 'ast:space:read' },
        },
        {
          path: 'assets/gateways',
          name: 'asset-gateways',
          component: () => import('@/modules/asset/views/GatewaysView.vue'),
          meta: { title: '采集配置', permission: 'ast:gateway:read' },
        },
        {
          path: 'system/users',
          name: 'system-users',
          component: () => import('@/modules/system/views/UsersView.vue'),
          meta: { title: '用户管理', permission: 'iam:user:read' },
        },
        {
          path: 'system/roles',
          name: 'system-roles',
          component: () => import('@/modules/system/views/RolesView.vue'),
          meta: { title: '角色权限', permission: 'iam:role:read' },
        },
        {
          path: 'system/audit',
          name: 'system-audit',
          component: () => import('@/modules/system/views/AuditLogsView.vue'),
          meta: { title: '审计日志', permission: 'iam:audit:read' },
        },
        {
          path: 'control/settings',
          name: 'control-settings',
          component: () => import('@/modules/control/views/ControlSettingsView.vue'),
          meta: { title: '控制设置', permission: 'ctl:setting:read' },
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
