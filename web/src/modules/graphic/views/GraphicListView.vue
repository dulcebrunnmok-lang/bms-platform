<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">组态画面</h2>
        <p class="page-subtitle">维护组态画面、发布版本与楼层平面绑定，预览即按已发布版本渲染</p>
      </div>
      <div class="toolbar">
        <el-button @click="reload">刷新</el-button>
        <el-button v-if="canWrite" :loading="importingBuiltin" @click="importBuiltin">
          {{ importingBuiltin ? '导入中…' : '导入内置模板' }}
        </el-button>
        <el-button v-if="canWrite" type="primary" @click="creating = !creating">
          {{ creating ? '收起新建' : '新建画面' }}
        </el-button>
      </div>
    </header>

    <div class="panel filter-panel">
      <div class="filter-bar">
        <div class="filter-item">
          <span>类型</span>
          <el-select v-model="kind" placeholder="全部类型" style="width: 168px" @change="reload">
            <el-option label="全部类型" value="" />
            <el-option label="设备模板画面" value="EQUIP_TEMPLATE" />
            <el-option label="自定义画面" value="CUSTOM" />
            <el-option label="楼层平面图" value="FLOOR_PLAN" />
          </el-select>
        </div>
        <span class="spacer" />
        <span class="hint">共 {{ total }} 张画面</span>
      </div>
    </div>

    <section v-if="creating" class="panel">
      <div class="panel-head">
        <h3 class="panel-title">新建画面</h3>
        <span class="hint">创建后跳转到组态编辑器继续绘制</span>
      </div>
      <div class="panel-body">
        <el-form :model="form" inline @submit.prevent="create">
          <el-form-item label="名称" required>
            <el-input
              v-model.trim="form.name"
              maxlength="128"
              placeholder="如 一层空调箱"
              style="width: 220px"
            />
          </el-form-item>
          <el-form-item label="类型" required>
            <el-select v-model="form.kind" style="width: 180px">
              <el-option label="自定义画面" value="CUSTOM" />
              <el-option label="设备模板画面" value="EQUIP_TEMPLATE" />
              <el-option label="楼层平面图" value="FLOOR_PLAN" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="form.kind === 'EQUIP_TEMPLATE'" label="设备类型" required>
            <el-input
              v-model.trim="form.equipType"
              placeholder="如 ahu / doas / chiller"
              style="width: 200px"
            />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" native-type="submit" :loading="creatingSaving">
              {{ creatingSaving ? '创建中…' : '创建并编辑' }}
            </el-button>
          </el-form-item>
        </el-form>
      </div>
    </section>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />
    <el-alert
      v-if="notice != null"
      :title="notice"
      type="success"
      :closable="false"
      show-icon
    />

    <div v-loading="loading" element-loading-text="画面加载中…" class="card-area">
      <div class="card-grid">
        <article v-for="item in graphics" :key="item.id" class="panel graphic-card">
          <div class="card-thumb" :class="`thumb-${item.kind.toLowerCase()}`">
            <span class="thumb-name">{{ item.name }}</span>
            <span class="thumb-sub">{{ item.equipType ?? kindLabel(item.kind) }}</span>
          </div>
          <div class="card-body">
            <h3 class="card-name" :title="item.name">{{ item.name }}</h3>
            <div class="card-tags">
              <el-tag size="small" type="info">{{ kindLabel(item.kind) }}</el-tag>
              <el-tag v-if="item.publishedVersion > 0" size="small" type="success">
                已发布 v{{ item.publishedVersion }}
              </el-tag>
              <el-tag v-else size="small" type="warning">未发布</el-tag>
              <el-tag v-if="item.equipType != null" size="small" type="primary">
                {{ item.equipType }}
              </el-tag>
            </div>
            <p class="card-meta">
              更新于
              <span class="mono">{{ formatTime(item.updatedAt) }}</span>
            </p>
          </div>
          <div class="card-actions">
            <el-button
              link
              type="primary"
              @click="
                router.push({
                  name: item.kind === 'FLOOR_PLAN' ? 'graphic-floor-plan' : 'graphic-runtime',
                  params: { id: item.id },
                })
              "
            >
              {{ item.kind === 'FLOOR_PLAN' ? '楼层平面' : '预览' }}
            </el-button>
            <el-button
              v-if="canWrite && item.kind !== 'FLOOR_PLAN'"
              link
              type="primary"
              @click="router.push({ name: 'graphic-editor', params: { id: item.id } })"
            >
              编辑
            </el-button>
            <el-button
              v-if="canWrite"
              link
              type="primary"
              :disabled="publishingId != null || item.draftContent == null"
              :title="item.draftContent == null ? '草稿为空，无法发布' : ''"
              @click="publish(item)"
            >
              {{ publishingId === item.id ? '发布中…' : '发布草稿' }}
            </el-button>
          </div>
        </article>
      </div>

      <el-empty
        v-if="!loading && graphics.length === 0"
        description="暂无组态画面，可新建画面或导入内置模板"
      />
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'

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
.filter-panel {
  padding: 12px 16px;
}

.card-area {
  min-height: 160px;
}

.card-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(268px, 1fr));
  gap: 16px;
}

.card-grid:empty {
  display: none;
}

.graphic-card {
  display: flex;
  flex-direction: column;
  overflow: hidden;
}

.card-thumb {
  display: flex;
  flex-direction: column;
  justify-content: flex-end;
  gap: 2px;
  height: 104px;
  padding: 12px 14px;
  color: #f8fafc;
  background: linear-gradient(135deg, var(--bms-bg-sidebar), var(--bms-primary));
}

.card-thumb.thumb-custom {
  background: linear-gradient(135deg, var(--bms-bg-sidebar), #0ea5e9);
}

.card-thumb.thumb-floor_plan {
  background: linear-gradient(135deg, #1e293b, #7c3aed);
}

.thumb-name {
  font-size: 13px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.thumb-sub {
  font-size: 11px;
  opacity: 0.78;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.card-body {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 14px 4px;
}

.card-name {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.card-tags {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.card-meta {
  margin: 0;
  font-size: 12px;
  color: var(--bms-text-muted);
}

.card-actions {
  display: flex;
  align-items: center;
  gap: 4px;
  margin-top: auto;
  padding: 8px 10px;
  border-top: 1px solid var(--bms-border);
}
</style>
