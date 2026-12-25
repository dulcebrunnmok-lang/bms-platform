<template>
  <section class="graphic-list">
    <header class="page-head">
      <h2 class="page-title">组态画面</h2>
      <label class="filter">
        <span>类型</span>
        <select v-model="kind" @change="reload">
          <option value="">全部</option>
          <option value="EQUIP_TEMPLATE">设备模板画面</option>
          <option value="CUSTOM">自定义画面</option>
          <option value="FLOOR_PLAN">平面图</option>
        </select>
      </label>
      <span class="hint">共 {{ total }} 张</span>
      <span class="spacer" />
      <button
        v-if="canWrite"
        type="button"
        class="primary"
        :disabled="importingBuiltin"
        @click="importBuiltin"
      >
        {{ importingBuiltin ? '导入中…' : '导入内置模板' }}
      </button>
      <button v-if="canWrite" type="button" class="primary" @click="creating = !creating">
        {{ creating ? '收起' : '新建画面' }}
      </button>
    </header>

    <form v-if="creating" class="create-panel" @submit.prevent="create">
      <label class="field">
        <span>名称</span>
        <input v-model.trim="form.name" type="text" required maxlength="128" />
      </label>
      <label class="field">
        <span>类型</span>
        <select v-model="form.kind">
          <option value="CUSTOM">自定义画面</option>
          <option value="EQUIP_TEMPLATE">设备模板画面</option>
          <option value="FLOOR_PLAN">楼层平面图</option>
        </select>
      </label>
      <label v-if="form.kind === 'EQUIP_TEMPLATE'" class="field">
        <span>设备类型</span>
        <input v-model.trim="form.equipType" type="text" placeholder="如 ahu / doas / chiller" />
      </label>
      <button type="submit" class="primary" :disabled="creatingSaving">
        {{ creatingSaving ? '创建中…' : '创建并编辑' }}
      </button>
    </form>

    <p v-if="errorMessage != null" class="page-error" role="alert">{{ errorMessage }}</p>
    <p v-if="notice != null" class="page-notice" role="status">{{ notice }}</p>

    <div class="panel">
      <table class="graphic-table">
        <thead>
          <tr>
            <th>名称</th>
            <th>类型</th>
            <th>设备类型</th>
            <th>发布版本</th>
            <th>更新时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="item in graphics" :key="item.id">
            <td>{{ item.name }}</td>
            <td>{{ kindLabel(item.kind) }}</td>
            <td>{{ item.equipType ?? '—' }}</td>
            <td>{{ item.publishedVersion > 0 ? `v${item.publishedVersion}` : '未发布' }}</td>
            <td class="mono">{{ formatTime(item.updatedAt) }}</td>
            <td class="actions">
              <RouterLink
                class="link"
                :to="
                  item.kind === 'FLOOR_PLAN'
                    ? { name: 'graphic-floor-plan', params: { id: item.id } }
                    : { name: 'graphic-runtime', params: { id: item.id } }
                "
              >
                {{ item.kind === 'FLOOR_PLAN' ? '平面图' : '打开' }}
              </RouterLink>
              <RouterLink
                v-if="canWrite && item.kind !== 'FLOOR_PLAN'"
                class="link"
                :to="{ name: 'graphic-editor', params: { id: item.id } }"
              >
                编辑
              </RouterLink>
              <button
                v-if="canWrite"
                type="button"
                class="link-button"
                :disabled="publishingId != null || item.draftContent == null"
                :title="item.draftContent == null ? '草稿为空，无法发布' : ''"
                @click="publish(item)"
              >
                {{ publishingId === item.id ? '发布中…' : '发布草稿' }}
              </button>
            </td>
          </tr>
          <tr v-if="loading">
            <td colspan="6" class="empty">加载中…</td>
          </tr>
          <tr v-else-if="graphics.length === 0">
            <td colspan="6" class="empty">暂无组态画面</td>
          </tr>
        </tbody>
      </table>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { RouterLink, useRouter } from 'vue-router'

import { graphicApi, type Graphic, type GraphicKind } from '@/api/graphics'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const router = useRouter()

const graphics = ref<Graphic[]>([])

const total = ref(0)

const kind = ref<GraphicKind | ''>('')

const loading = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

const publishingId = ref<string | null>(null)

const creating = ref(false)

const creatingSaving = ref(false)

const importingBuiltin = ref(false)

const form = reactive({ name: '', kind: 'CUSTOM' as GraphicKind, equipType: '' })

const canWrite = computed(() => auth.hasPermission('gfx:graphic:write'))

onMounted(() => {
  void reload()
})

watch(
  () => auth.activeProjectId,
  () => {
    void reload()
  },
)

async function reload(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const page = await graphicApi.list({ kind: kind.value })
    graphics.value = page.items
    total.value = page.total
  } catch (error) {
    graphics.value = []
    total.value = 0
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

async function importBuiltin(): Promise<void> {
  importingBuiltin.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const items = await graphicApi.initBuiltinTemplates()
    notice.value = `内置模板画面已就绪（${items.length} 张）`
    await reload()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    importingBuiltin.value = false
  }
}

async function create(): Promise<void> {
  if (form.name === '') {
    errorMessage.value = '画面名称不能为空'
    return
  }
  if (form.kind === 'EQUIP_TEMPLATE' && form.equipType === '') {
    errorMessage.value = '模板画面必须指定设备类型'
    return
  }
  creatingSaving.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const created = await graphicApi.create({
      name: form.name,
      kind: form.kind,
      equipType: form.kind === 'EQUIP_TEMPLATE' ? form.equipType : null,
    })
    creating.value = false
    await router.push({ name: 'graphic-editor', params: { id: created.id } })
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    creatingSaving.value = false
  }
}

async function publish(item: Graphic): Promise<void> {
  publishingId.value = item.id
  errorMessage.value = null
  notice.value = null
  try {
    const published = await graphicApi.publish(item.id)
    notice.value = `已发布「${published.name}」v${published.publishedVersion}`
    await reload()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    publishingId.value = null
  }
}

function kindLabel(value: GraphicKind): string {
  if (value === 'EQUIP_TEMPLATE') {
    return '设备模板'
  }
  if (value === 'FLOOR_PLAN') {
    return '平面图'
  }
  return '自定义'
}

function formatTime(value: string | undefined): string {
  if (value == null || value === '') {
    return '—'
  }
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? '—'
    : date.toLocaleString('zh-CN', { hour12: false })
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '加载数据失败，请稍后重试'
}
</script>

<style scoped>
.graphic-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.page-head {
  display: flex;
  align-items: center;
  gap: 12px;
}

.page-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.filter {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--bms-text-secondary);
}

.filter select {
  height: 26px;
  padding: 0 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 13px;
}

.hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.spacer {
  flex: 1;
}

.primary {
  height: 26px;
  padding: 0 10px;
  border: 1px solid #2563eb;
  border-radius: 4px;
  background: #2563eb;
  color: #ffffff;
  font-size: 12px;
  cursor: pointer;
}

.primary:disabled {
  border-color: #93c5fd;
  background: #93c5fd;
  cursor: not-allowed;
}

.create-panel {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 10px 12px;
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
}

.field {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field input,
.field select {
  height: 26px;
  padding: 0 6px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 12px;
}

.page-error,
.page-notice {
  margin: 0;
  padding: 8px 12px;
  border-radius: 4px;
  font-size: 13px;
}

.page-error {
  border: 1px solid #fecaca;
  background: #fef2f2;
  color: #b91c1c;
}

.page-notice {
  border: 1px solid #bbf7d0;
  background: #f0fdf4;
  color: #15803d;
}

.panel {
  border: 1px solid var(--bms-border);
  border-radius: 6px;
  background: var(--bms-bg);
  padding: 12px;
  overflow: auto;
}

.graphic-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.graphic-table th,
.graphic-table td {
  padding: 6px 8px;
  border-bottom: 1px solid var(--bms-border);
  text-align: left;
  white-space: nowrap;
}

.graphic-table th {
  background: var(--bms-bg-muted);
  font-weight: 500;
  color: var(--bms-text-secondary);
}

.actions {
  display: flex;
  gap: 10px;
}

.link,
.link-button {
  color: #2563eb;
  font-size: 13px;
  text-decoration: none;
}

.link-button {
  border: none;
  background: none;
  padding: 0;
  cursor: pointer;
}

.link-button:disabled {
  color: var(--bms-text-secondary);
  cursor: not-allowed;
}

.mono {
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 12px;
}

.empty {
  padding: 12px 8px;
  color: var(--bms-text-secondary);
  font-size: 12px;
  text-align: center;
}
</style>
