<template>
  <span class="conn-badge" :class="tone" :title="detail">
    <span class="conn-dot" aria-hidden="true"></span>
    <span>{{ label }}</span>
  </span>
</template>

<script setup lang="ts">
import { computed } from 'vue'

import { useRealtimeStore } from '@/stores/realtime'

const realtime = useRealtimeStore()

const label = computed(() => {
  switch (realtime.connection) {
    case 'connected':
      return '通讯正常'
    case 'connecting':
      return '正在连接'
    case 'disconnected':
      return '通讯中断'
    default:
      return '未连接'
  }
})

const tone = computed(() => {
  switch (realtime.connection) {
    case 'connected':
      return 'ok'
    case 'connecting':
      return 'pending'
    default:
      return 'lost'
  }
})

const detail = computed(() => realtime.connectionReason ?? label.value)
</script>

<style scoped>
.conn-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 12px;
  border: 1px solid var(--bms-border);
  color: var(--bms-text-secondary);
  background: var(--bms-bg-muted);
}

.conn-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--bms-text-secondary);
}

.conn-badge.ok {
  color: #047857;
  border-color: #a7f3d0;
  background: #ecfdf5;
}

.conn-badge.ok .conn-dot {
  background: #10b981;
}

.conn-badge.pending {
  color: #92400e;
  border-color: #fde68a;
  background: #fffbeb;
}

.conn-badge.pending .conn-dot {
  background: #f59e0b;
}

.conn-badge.lost {
  color: var(--bms-text-secondary);
  border-color: var(--bms-border);
  background: var(--bms-bg-muted);
}

.conn-badge.lost .conn-dot {
  background: var(--bms-text-secondary);
}
</style>
