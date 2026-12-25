<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">审计日志</h2>
        <p class="page-subtitle">所有写操作留痕，日志只读不可修改</p>
      </div>
      <div class="toolbar">
        <el-button @click="reload">刷新</el-button>
      </div>
    </header>

    <section class="panel">
      <div class="panel-head">
        <div class="toolbar">
          <el-input
            v-model="action"
            placeholder="按动作筛选，如 iam:user:create"
            clearable
            style="width: 260px"
            @keyup.enter="reload"
          />
          <el-date-picker
            v-model="range"
            type="datetimerange"
            start-placeholder="开始时间"
            end-placeholder="结束时间"
            value-format="YYYY-MM-DDTHH:mm:ss[Z]"
            style="width: 360px"
          />
          <el-button @click="reload">查询</el-button>
        </div>
        <span class="hint">已加载 {{ logs.length }} 条</span>
      </div>
      <div class="panel-body">
        <el-table v-loading="loading" :data="logs" size="small" border empty-text="暂无审计记录">
          <el-table-column prop="at" label="时间" width="190" />
          <el-table-column prop="action" label="动作" min-width="180" />
          <el-table-column prop="actorId" label="操作人" width="180" />
          <el-table-column prop="target" label="对象" min-width="160" />
          <el-table-column prop="ip" label="来源 IP" width="140" />
          <el-table-column label="详情" min-width="220">
            <template #default="{ row }">
              <span class="mono">{{ row.detail == null ? '—' : JSON.stringify(row.detail) }}</span>
            </template>
          </el-table-column>
        </el-table>
        <div class="pager">
          <el-button :disabled="nextCursor == null" :loading="loading" @click="loadMore">
            加载更多
          </el-button>
        </div>
      </div>
    </section>
  </section>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'

import { iamApi, type AuditLog } from '@/api/iam'

const logs = ref<AuditLog[]>([])
const action = ref('')
const range = ref<[string, string] | null>(null)
const nextCursor = ref<string | null>(null)
const loading = ref(false)

function errorText(error: unknown): string {
  return error instanceof Error ? error.message : '操作失败'
}

async function fetchPage(cursor?: string): Promise<void> {
  loading.value = true
  try {
    const slice = await iamApi.listAuditLogs({
      cursor,
      size: 50,
      action: action.value.trim() === '' ? undefined : action.value.trim(),
      from: range.value?.[0],
      to: range.value?.[1],
    })
    logs.value = cursor == null ? slice.items : [...logs.value, ...slice.items]
    nextCursor.value = slice.nextCursor ?? null
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    loading.value = false
  }
}

async function reload(): Promise<void> {
  nextCursor.value = null
  await fetchPage()
}

async function loadMore(): Promise<void> {
  if (nextCursor.value == null) {
    return
  }
  await fetchPage(nextCursor.value)
}

onMounted(reload)
</script>

<style scoped>
.hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.pager {
  display: flex;
  justify-content: center;
  margin-top: 12px;
}
</style>
