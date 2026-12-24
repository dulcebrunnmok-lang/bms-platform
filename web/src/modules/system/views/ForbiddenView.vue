<template>
  <section class="forbidden">
    <h2 class="page-title">无权访问</h2>
    <p class="page-hint">当前账号没有该页面的权限码，请联系管理员分配角色。</p>
    <RouterLink class="back-link" to="/monitor">返回实时监控</RouterLink>
  </section>
</template>

<script setup lang="ts">
import { RouterLink } from 'vue-router'
</script>

<style scoped>
.forbidden {
  padding: 24px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
}

.page-title {
  margin: 0 0 8px;
  font-size: 15px;
  font-weight: 600;
}

.page-hint {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--bms-text-secondary);
}

.back-link {
  font-size: 13px;
  color: #2563eb;
}
</style>
