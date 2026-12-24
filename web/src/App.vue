<template>
  <div class="app-shell">
    <header class="app-header">
      <span class="app-title">BMS Platform</span>
      <span class="app-subtitle">楼控 + 能耗 + 可视化综合平台</span>
    </header>
    <main class="app-main">
      <RouterView />
    </main>
  </div>
</template>

<script setup lang="ts"></script>

<style scoped>
.app-shell {
  display: flex;
  flex-direction: column;
  min-height: 100vh;
}

.app-header {
  display: flex;
  align-items: baseline;
  gap: 12px;
  padding: 12px 20px;
  border-bottom: 1px solid var(--bms-border);
}

.app-title {
  font-size: 16px;
  font-weight: 600;
}

.app-subtitle {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.app-main {
  flex: 1;
  padding: 20px;
}
</style>
