<template>
  <div class="app-shell">
    <header class="app-header">
      <div class="brand">BMS Platform</div>
      <nav class="nav">
        <RouterLink class="nav-link" to="/monitor">实时监控</RouterLink>
        <RouterLink class="nav-link" to="/history">历史曲线</RouterLink>
        <RouterLink class="nav-link" to="/alarms">活动告警</RouterLink>
        <RouterLink class="nav-link" to="/alarms/history">历史告警</RouterLink>
        <RouterLink class="nav-link" to="/graphics">组态画面</RouterLink>
        <RouterLink class="nav-link" to="/energy">能耗总览</RouterLink>
        <RouterLink class="nav-link" to="/energy/analysis">分项与排名</RouterLink>
        <RouterLink class="nav-link" to="/energy/meters">计量结算</RouterLink>
        <RouterLink class="nav-link" to="/strategy">策略联动</RouterLink>
        <RouterLink class="nav-link" to="/reports">报表</RouterLink>
        <RouterLink class="nav-link" to="/ops">系统运维</RouterLink>
      </nav>
      <div class="header-right">
        <label class="project-picker">
          <span>项目</span>
          <select :value="auth.activeProjectId ?? ''" @change="onProjectChange">
            <option v-for="project in auth.projects" :key="project.id" :value="project.id">
              {{ project.name }}
            </option>
          </select>
        </label>
        <ConnectionStatus />
        <span class="user-name">{{ userLabel }}</span>
        <button class="logout" type="button" @click="onLogout">退出</button>
      </div>
    </header>
    <main class="app-main">
      <RouterView />
    </main>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted } from 'vue'
import { RouterLink, RouterView, useRouter } from 'vue-router'

import ConnectionStatus from '@/components/ConnectionStatus.vue'
import { useAuthStore } from '@/stores/auth'
import { useRealtimeStore } from '@/stores/realtime'

const auth = useAuthStore()
const realtime = useRealtimeStore()
const router = useRouter()

const userLabel = computed(() => auth.user?.displayName ?? auth.user?.username ?? '')

onMounted(() => {
  realtime.connect()
})

onBeforeUnmount(() => {
  realtime.disconnect()
})

function onProjectChange(event: Event): void {
  const id = (event.target as HTMLSelectElement).value
  if (id === '' || id === auth.activeProjectId) {
    return
  }
  auth.setProject(id)
  // 项目上下文变化后实时连接需重新鉴权，各页面监听 activeProjectId 重新加载数据
  realtime.reconnect()
}

async function onLogout(): Promise<void> {
  realtime.reset()
  await auth.logout()
  await router.push({ name: 'login' })
}
</script>

<style scoped>
.app-shell {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
}

.app-header {
  display: flex;
  align-items: center;
  gap: 24px;
  padding: 10px 20px;
  border-bottom: 1px solid var(--bms-border);
  background: var(--bms-bg);
}

.brand {
  font-size: 16px;
  font-weight: 600;
}

.nav {
  display: flex;
  gap: 16px;
}

.nav-link {
  color: var(--bms-text-secondary);
  text-decoration: none;
  font-size: 13px;
  padding: 4px 0;
  border-bottom: 2px solid transparent;
}

.nav-link.router-link-active {
  color: var(--bms-text);
  border-bottom-color: #2563eb;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-left: auto;
  font-size: 13px;
}

.project-picker {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--bms-text-secondary);
}

.project-picker select {
  height: 28px;
  padding: 0 8px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 13px;
}

.user-name {
  color: var(--bms-text-secondary);
}

.logout {
  border: none;
  background: none;
  color: #2563eb;
  cursor: pointer;
  font-size: 13px;
  padding: 0;
}

.app-main {
  flex: 1;
  padding: 16px 20px 24px;
  background: var(--bms-bg-muted);
}
</style>
