<template>
  <div class="shell">
    <aside class="sidebar" :class="{ collapsed }">
      <div class="brand">
        <span class="brand-mark">B</span>
        <span class="brand-text">
          <strong>BMS Platform</strong>
          <small>楼宇自控平台</small>
        </span>
      </div>

      <nav class="nav">
        <div class="nav-filter">
          <input
            v-model.trim="keyword"
            type="search"
            placeholder="筛选菜单"
            aria-label="筛选菜单"
          />
        </div>
        <div v-for="group in visibleGroups" :key="group.title" class="nav-group">
          <p class="nav-group-title">{{ group.title }}</p>
          <RouterLink
            v-for="item in group.items"
            :key="item.to"
            :to="item.to"
            class="nav-item"
            :class="{ active: isActive(item) }"
          >
            <span class="nav-dot" />
            <span>{{ item.label }}</span>
          </RouterLink>
        </div>
        <p v-if="visibleGroups.length === 0" class="nav-empty">没有匹配的菜单</p>
      </nav>

      <div class="sidebar-foot">
        <div class="avatar">{{ userInitial }}</div>
        <div class="foot-text">
          <strong>{{ userLabel }}</strong>
          <small>{{ auth.activeProject?.name ?? '未选择项目' }}</small>
        </div>
        <button type="button" class="logout" title="退出登录" @click="onLogout">退出</button>
      </div>
    </aside>

    <div class="main">
      <header class="topbar">
        <div class="top-left">
          <button
            type="button"
            class="sidebar-toggle"
            :title="collapsed ? '展开导航' : '收起导航'"
            :aria-label="collapsed ? '展开导航' : '收起导航'"
            @click="toggleSidebar"
          >
            <svg
              width="16"
              height="16"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              stroke-width="1.8"
              stroke-linecap="round"
            >
              <path d="M4 6h16M4 12h16M4 18h16" />
            </svg>
          </button>
          <div class="crumb">
            <span class="crumb-group">{{ currentGroup }}</span>
            <span class="crumb-sep">/</span>
            <strong>{{ currentTitle }}</strong>
          </div>
        </div>
        <div class="top-actions">
          <label class="project-picker">
            <span>项目</span>
            <el-select
              :model-value="auth.activeProjectId ?? ''"
              size="small"
              style="width: 190px"
              @change="onProjectChange"
            >
              <el-option
                v-for="project in auth.projects"
                :key="project.id"
                :label="project.name"
                :value="project.id"
              />
            </el-select>
          </label>
          <ConnectionStatus />
        </div>
      </header>

      <main class="content">
        <RouterView />
      </main>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'

import ConnectionStatus from '@/components/ConnectionStatus.vue'
import { useAuthStore } from '@/stores/auth'
import { useRealtimeStore } from '@/stores/realtime'

interface NavItem {
  to: string
  label: string
  permission?: string
  exact?: boolean
}

interface NavGroup {
  title: string
  items: NavItem[]
}

const auth = useAuthStore()
const realtime = useRealtimeStore()
const router = useRouter()
const route = useRoute()

const SIDEBAR_KEY = 'bms.layout.sidebar.collapsed'

/** 左侧导航折叠状态：本地记住，窄屏时方便给内容区让位。 */
const collapsed = ref(readCollapsed())

const keyword = ref('')

const groups: NavGroup[] = [
  {
    title: '监控中心',
    items: [
      { to: '/monitor', label: '实时监控', permission: 'rt:value:read' },
      { to: '/history', label: '历史曲线', permission: 'rt:value:read' },
      { to: '/alarms', label: '活动告警', permission: 'alm:alarm:read', exact: true },
      { to: '/alarms/history', label: '历史告警', permission: 'alm:alarm:read', exact: true },
      { to: '/alarms/rules', label: '告警规则', permission: 'alm:rule:read', exact: true },
      { to: '/alarms/notify', label: '通知策略', permission: 'alm:notify:read', exact: true },
    ],
  },
  {
    title: '可视化',
    items: [
      { to: '/visual', label: '可视化总览', permission: 'gfx:graphic:read', exact: true },
      { to: '/visual/equipment', label: '设备三维模型', permission: 'gfx:graphic:read' },
      { to: '/graphics', label: '组态画面', permission: 'gfx:graphic:read' },
    ],
  },
  {
    title: '能耗管理',
    items: [
      { to: '/energy', label: '能耗总览', permission: 'nrg:summary:read', exact: true },
      { to: '/energy/analysis', label: '分项与排名', permission: 'nrg:summary:read' },
      { to: '/energy/meters', label: '计量与结算', permission: 'nrg:settlement:read' },
      { to: '/energy/tariffs', label: '费率与账单', permission: 'nrg:tariff:read' },
      { to: '/ai/anomalies', label: 'AI 能耗异常', permission: 'ai:anomaly:read' },
    ],
  },
  {
    title: '策略与报表',
    items: [
      { to: '/strategy', label: '策略联动', permission: 'strategy:schedule:read' },
      { to: '/reports', label: '报表', permission: 'rpt:report:read' },
    ],
  },
  {
    title: '资产配置',
    items: [
      { to: '/assets', label: '资产与点位', permission: 'ast:space:read', exact: true },
      { to: '/assets/gateways', label: '采集配置', permission: 'ast:gateway:read' },
    ],
  },
  {
    title: '系统管理',
    items: [
      { to: '/system/users', label: '用户管理', permission: 'iam:user:read' },
      { to: '/system/roles', label: '角色权限', permission: 'iam:role:read' },
      { to: '/system/audit', label: '审计日志', permission: 'iam:audit:read' },
      { to: '/control/settings', label: '控制设置', permission: 'ctl:setting:read' },
      { to: '/ops', label: '系统运维', permission: 'ops:gateway:read' },
    ],
  },
]

const visibleGroups = computed(() => {
  const needle = keyword.value.trim().toLowerCase()
  return groups
    .map((group) => ({
      ...group,
      items: group.items.filter(
        (item) =>
          (item.permission == null || auth.hasPermission(item.permission)) &&
          (needle === '' || item.label.toLowerCase().includes(needle)),
      ),
    }))
    .filter((group) => group.items.length > 0)
})

const userLabel = computed(() => auth.user?.displayName ?? auth.user?.username ?? '未登录')

const userInitial = computed(() => userLabel.value.slice(0, 1).toUpperCase())

const currentTitle = computed(() =>
  typeof route.meta.title === 'string' ? route.meta.title : 'BMS Platform',
)

const currentGroup = computed(() => {
  const matched = groups.find((group) => group.items.some((item) => isActive(item)))
  return matched?.title ?? '工作台'
})

function isActive(item: NavItem): boolean {
  if (item.exact === true) {
    return route.path === item.to
  }
  return route.path === item.to || route.path.startsWith(`${item.to}/`)
}

onMounted(() => {
  realtime.connect()
})

onBeforeUnmount(() => {
  realtime.disconnect()
})

function onProjectChange(id: string): void {
  if (id === '' || id === auth.activeProjectId) {
    return
  }
  auth.setProject(id)
  // 项目上下文变化后实时连接需重新鉴权，各页面监听 activeProjectId 重新加载数据
  realtime.reconnect()
  ElMessage.success(`已切换到「${auth.activeProject?.name ?? id}」`)
}

function toggleSidebar(): void {
  collapsed.value = !collapsed.value
  try {
    localStorage.setItem(SIDEBAR_KEY, collapsed.value ? '1' : '0')
  } catch {
    // 隐私模式下写入失败不影响使用
  }
}

function readCollapsed(): boolean {
  try {
    return localStorage.getItem(SIDEBAR_KEY) === '1'
  } catch {
    return false
  }
}

async function onLogout(): Promise<void> {
  try {
    await ElMessageBox.confirm('退出后需要重新登录才能继续操作，确认退出？', '退出登录', {
      type: 'warning',
      confirmButtonText: '退出',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  realtime.reset()
  await auth.logout()
  await router.push({ name: 'login' })
}
</script>

<style scoped>
.shell {
  display: flex;
  min-height: 100vh;
  background: var(--bms-bg-muted);
}

.sidebar {
  display: flex;
  flex-direction: column;
  width: 232px;
  flex-shrink: 0;
  background: var(--bms-bg-sidebar);
  color: #e2e8f0;
  transition: width 0.18s ease;
}

.sidebar.collapsed {
  width: 0;
  overflow: hidden;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 18px 18px 16px;
  border-bottom: 1px solid rgba(148, 163, 184, 0.16);
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border-radius: 9px;
  background: linear-gradient(135deg, #3b82f6, #1d4ed8);
  font-weight: 700;
  color: #fff;
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.brand-text strong {
  font-size: 14px;
}

.brand-text small {
  color: var(--bms-text-sidebar);
  font-size: 11px;
}

.nav {
  flex: 1;
  overflow-y: auto;
  padding: 12px 10px 20px;
}

.nav-filter {
  padding: 0 4px 10px;
}

.nav-filter input {
  width: 100%;
  height: 28px;
  padding: 0 9px;
  border: 1px solid rgba(148, 163, 184, 0.22);
  border-radius: 6px;
  background: rgba(148, 163, 184, 0.1);
  color: #e2e8f0;
  font-size: 12px;
  outline: none;
}

.nav-filter input::placeholder {
  color: #64748b;
}

.nav-filter input:focus {
  border-color: rgba(147, 197, 253, 0.6);
}

.nav-empty {
  margin: 16px 0 0;
  font-size: 12px;
  color: #64748b;
  text-align: center;
}

.nav-group + .nav-group {
  margin-top: 14px;
}

.nav-group-title {
  margin: 0 0 4px;
  padding: 0 10px;
  font-size: 11px;
  letter-spacing: 0.08em;
  color: #64748b;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 7px;
  font-size: 13px;
  color: var(--bms-text-sidebar);
  transition:
    background 0.15s ease,
    color 0.15s ease;
}

.nav-item:hover {
  background: var(--bms-bg-sidebar-hover);
  color: #e2e8f0;
}

.nav-item.active {
  background: rgba(37, 99, 235, 0.16);
  color: #93c5fd;
  font-weight: 600;
}

.nav-dot {
  width: 4px;
  height: 4px;
  border-radius: 50%;
  background: currentColor;
  opacity: 0.5;
}

.nav-item.active .nav-dot {
  opacity: 1;
}

.sidebar-foot {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 12px 14px;
  border-top: 1px solid rgba(148, 163, 184, 0.16);
}

.avatar {
  display: grid;
  place-items: center;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: #1e293b;
  color: #cbd5e1;
  font-size: 12px;
  font-weight: 600;
}

.foot-text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.3;
}

.foot-text strong {
  font-size: 12px;
  color: #e2e8f0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.foot-text small {
  font-size: 11px;
  color: #64748b;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.logout {
  margin-left: auto;
  border: none;
  background: none;
  color: #64748b;
  font-size: 12px;
  cursor: pointer;
  padding: 4px;
}

.logout:hover {
  color: #e2e8f0;
}

.main {
  display: flex;
  flex-direction: column;
  flex: 1;
  min-width: 0;
}

.topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  height: 56px;
  padding: 0 22px;
  background: var(--bms-bg);
  border-bottom: 1px solid var(--bms-border);
}

.top-left {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.sidebar-toggle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  flex: none;
  border: 1px solid var(--bms-border);
  border-radius: 7px;
  background: var(--bms-bg);
  color: var(--bms-text-secondary);
  cursor: pointer;
}

.sidebar-toggle:hover {
  border-color: var(--bms-border-strong);
  color: var(--bms-text);
}

.crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
  min-width: 0;
}

.crumb-group {
  color: var(--bms-text-muted);
}

.crumb-sep {
  color: var(--bms-border-strong);
}

.crumb strong {
  font-weight: 600;
}

.top-actions {
  display: flex;
  align-items: center;
  gap: 16px;
}

.project-picker {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.content {
  flex: 1;
  padding: 20px 22px 28px;
  overflow: auto;
}
</style>
