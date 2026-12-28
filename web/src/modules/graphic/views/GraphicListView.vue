<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">组态画面</h2>
        <p class="page-subtitle">
          维护组态画面、发布版本与楼层平面绑定；运行态只读取已发布内容，草稿修改不影响现场
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="reload">刷新</el-button>
        <el-button v-if="canWrite" :loading="importingBuiltin" @click="importBuiltin">
          {{ importingBuiltin ? '导入中…' : '导入内置模板' }}
        </el-button>
        <el-button v-if="canWrite" type="primary" @click="openCreate">新建画面</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">画面总数</div>
        <div class="stat-value">{{ total }}<span class="stat-unit">张</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">已发布</div>
        <div class="stat-value">{{ publishedCount }}<span class="stat-unit">张</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">草稿待发布</div>
        <div class="stat-value">{{ draftPendingCount }}<span class="stat-unit">张</span></div>
        <p class="stat-note">草稿修改需发布后才会在运行态生效</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">楼层平面</div>
        <div class="stat-value">{{ floorPlanCount }}<span class="stat-unit">张</span></div>
      </li>
    </ul>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />
    <el-alert v-if="notice != null" :title="notice" type="success" :closable="false" show-icon />

    <section class="panel">
      <div class="panel-body filter-bar">
        <el-input
          v-model="keyword"
          placeholder="按画面名称或设备类型筛选"
          clearable
          style="width: 240px"
        />
        <el-select v-model="kind" placeholder="全部类型" style="width: 170px" @change="reload">
          <el-option label="全部类型" value="" />
          <el-option label="设备模板画面" value="EQUIP_TEMPLATE" />
          <el-option label="自定义画面" value="CUSTOM" />
          <el-option label="楼层平面图" value="FLOOR_PLAN" />
        </el-select>
        <el-select v-model="publishFilter" placeholder="发布状态" clearable style="width: 150px">
          <el-option label="已发布" value="PUBLISHED" />
          <el-option label="未发布" value="UNPUBLISHED" />
          <el-option label="有草稿待发布" value="DRAFT" />
        </el-select>
        <el-select v-model="sortBy" style="width: 140px">
          <el-option label="按更新时间" value="updated" />
          <el-option label="按名称" value="name" />
        </el-select>
        <el-button v-if="hasFilter" link type="primary" @click="resetFilters">清空筛选</el-button>
        <span class="spacer" />
        <span class="hint">
          共 {{ filteredGraphics.length }} 张画面<template v-if="truncated">
            （服务端 {{ total }} 张，仅展示前 200 张）</template
          >
        </span>
      </div>
    </section>

    <div v-loading="loading" element-loading-text="画面加载中…" class="card-area">
      <div class="card-grid">
        <article v-for="item in filteredGraphics" :key="item.id" class="panel graphic-card">
          <div class="card-thumb" :class="`thumb-${item.kind.toLowerCase()}`">
            <span class="thumb-name">{{ item.name }}</span>
            <span class="thumb-sub">{{ item.equipType ?? kindLabel(item.kind) }}</span>
          </div>
          <div class="card-body">
            <h3 class="card-name" :title="item.name">{{ item.name }}</h3>
            <div class="card-tags">
              <el-tag size="small" type="info">{{ kindLabel(item.kind) }}</el-tag>
              <el-tag v-if="item.equipType != null" size="small" effect="plain">
                {{ item.equipType }}
              </el-tag>
              <el-tag v-if="item.publishedVersion > 0" size="small" type="success">
                已发布 v{{ item.publishedVersion }}
              </el-tag>
              <el-tag v-else size="small" type="warning">未发布</el-tag>
              <el-tag v-if="item.draftContent != null" size="small" type="primary">
                草稿待发布
              </el-tag>
            </div>
            <p class="card-meta">
              更新于 <span class="mono">{{ formatTime(item.updatedAt) }}</span>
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
              :loading="publishingId === item.id"
              :disabled="publishingId != null || item.draftContent == null"
              :title="item.draftContent == null ? '草稿为空，无法发布' : '发布后运行态立即生效'"
              @click="publish(item)"
            >
              发布草稿
            </el-button>
            <span class="spacer" />
            <el-dropdown
              v-if="canWrite"
              trigger="click"
              @command="(command: string) => onCommand(command, item)"
            >
              <el-button link type="primary">更多</el-button>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item command="rename">重命名</el-dropdown-item>
                  <el-dropdown-item command="duplicate">复制为新画面</el-dropdown-item>
                  <el-dropdown-item command="delete" divided>删除画面</el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </div>
        </article>
      </div>

      <el-empty
        v-if="!loading && filteredGraphics.length === 0"
        :description="
          graphics.length === 0
            ? '暂无组态画面，可新建画面或导入内置模板'
            : '没有符合筛选条件的画面'
        "
      >
        <el-button v-if="canWrite && graphics.length === 0" type="primary" @click="openCreate">
          新建画面
        </el-button>
      </el-empty>
    </div>

    <el-dialog v-model="createVisible" title="新建画面" width="480px">
      <el-form :model="createForm" label-width="92px">
        <el-form-item label="画面名称" required>
          <el-input v-model.trim="createForm.name" maxlength="128" placeholder="如 一层空调箱" />
        </el-form-item>
        <el-form-item label="画面类型" required>
          <el-select v-model="createForm.kind" style="width: 100%">
            <el-option label="自定义画面" value="CUSTOM" />
            <el-option label="设备模板画面" value="EQUIP_TEMPLATE" />
            <el-option label="楼层平面图" value="FLOOR_PLAN" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="createForm.kind === 'EQUIP_TEMPLATE'" label="设备类型" required>
          <el-input v-model.trim="createForm.equipType" placeholder="如 ahu / doas / chiller" />
          <p class="form-hint">模板画面按设备类型的语义键绑定点位，运行态需先选择设备。</p>
        </el-form-item>
        <p v-if="createForm.kind === 'FLOOR_PLAN'" class="form-hint form-hint-block">
          楼层平面图创建后进入平面编辑器，可上传底图并放置设备与传感器。
        </p>
        <el-alert
          v-if="formError != null"
          :title="formError"
          type="error"
          :closable="false"
          show-icon
        />
      </el-form>
      <template #footer>
        <el-button @click="createVisible = false">取消</el-button>
        <el-button type="primary" :loading="creatingSaving" @click="create">
          {{ creatingSaving ? '创建中…' : '创建并编辑' }}
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="renameVisible" title="重命名画面" width="440px">
      <el-form label-width="88px">
        <el-form-item label="画面名称" required>
          <el-input v-model.trim="renameName" maxlength="128" />
        </el-form-item>
        <el-alert
          v-if="renameError != null"
          :title="renameError"
          type="error"
          :closable="false"
          show-icon
        />
      </el-form>
      <template #footer>
        <el-button @click="renameVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveRename">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useRouter } from 'vue-router'

import { graphicApi, type Graphic, type GraphicKind } from '@/api/graphics'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const router = useRouter()

const graphics = ref<Graphic[]>([])

const total = ref(0)

const loading = ref(false)

const errorMessage = ref<string | null>(null)

const notice = ref<string | null>(null)

const publishingId = ref<string | null>(null)

const saving = ref(false)

const creatingSaving = ref(false)

const importingBuiltin = ref(false)

const createVisible = ref(false)

const renameVisible = ref(false)

const formError = ref<string | null>(null)

const renameError = ref<string | null>(null)

const renameTarget = ref<Graphic | null>(null)

const renameName = ref('')

const kind = ref<GraphicKind | ''>('')

const keyword = ref('')

const publishFilter = ref<'' | 'PUBLISHED' | 'UNPUBLISHED' | 'DRAFT'>('')

const sortBy = ref<'updated' | 'name'>('updated')

const createForm = reactive({ name: '', kind: 'CUSTOM' as GraphicKind, equipType: '' })

const canWrite = computed(() => auth.hasPermission('gfx:graphic:write'))

const truncated = computed(() => total.value > graphics.value.length)

const hasFilter = computed(
  () => keyword.value.trim() !== '' || publishFilter.value !== '' || kind.value !== '',
)

const publishedCount = computed(
  () => graphics.value.filter((item) => item.publishedVersion > 0).length,
)

const draftPendingCount = computed(
  () => graphics.value.filter((item) => item.draftContent != null).length,
)

const floorPlanCount = computed(
  () => graphics.value.filter((item) => item.kind === 'FLOOR_PLAN').length,
)

const filteredGraphics = computed(() => {
  const trimmed = keyword.value.trim().toLowerCase()
  const result = graphics.value.filter((item) => {
    if (trimmed !== '') {
      const haystack = `${item.name} ${item.equipType ?? ''}`.toLowerCase()
      if (!haystack.includes(trimmed)) {
        return false
      }
    }
    if (publishFilter.value === 'PUBLISHED' && item.publishedVersion === 0) {
      return false
    }
    if (publishFilter.value === 'UNPUBLISHED' && item.publishedVersion > 0) {
      return false
    }
    if (publishFilter.value === 'DRAFT' && item.draftContent == null) {
      return false
    }
    return true
  })
  return [...result].sort((a, b) => {
    if (sortBy.value === 'name') {
      return a.name.localeCompare(b.name, 'zh-CN')
    }
    return timeValue(b.updatedAt) - timeValue(a.updatedAt)
  })
})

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
    const page = await graphicApi.list({
      kind: kind.value === '' ? undefined : kind.value,
      page: 1,
      size: 200,
    })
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

function resetFilters(): void {
  keyword.value = ''
  publishFilter.value = ''
  sortBy.value = 'updated'
  if (kind.value !== '') {
    kind.value = ''
    void reload()
  }
}

function openCreate(): void {
  createForm.name = ''
  createForm.kind = 'CUSTOM'
  createForm.equipType = ''
  formError.value = null
  createVisible.value = true
}

async function importBuiltin(): Promise<void> {
  importingBuiltin.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const items = await graphicApi.initBuiltinTemplates()
    notice.value = `内置模板画面已就绪（${items.length} 张），已存在的画面不会被覆盖`
    await reload()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    importingBuiltin.value = false
  }
}

async function create(): Promise<void> {
  formError.value = null
  if (createForm.name === '') {
    formError.value = '画面名称不能为空'
    return
  }
  if (createForm.kind === 'EQUIP_TEMPLATE' && createForm.equipType === '') {
    formError.value = '模板画面必须指定设备类型'
    return
  }
  creatingSaving.value = true
  try {
    const created = await graphicApi.create({
      name: createForm.name,
      kind: createForm.kind,
      equipType: createForm.kind === 'EQUIP_TEMPLATE' ? createForm.equipType : null,
    })
    createVisible.value = false
    await router.push({
      name: created.kind === 'FLOOR_PLAN' ? 'graphic-floor-plan' : 'graphic-editor',
      params: { id: created.id },
    })
  } catch (error) {
    formError.value = toMessage(error)
  } finally {
    creatingSaving.value = false
  }
}

async function publish(item: Graphic): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `发布后运行态立即使用最新草稿（v${item.publishedVersion + 1}），确认发布「${item.name}」？`,
      '发布画面',
      { type: 'info', confirmButtonText: '发布', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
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

function onCommand(command: string, item: Graphic): void {
  if (command === 'rename') {
    renameTarget.value = item
    renameName.value = item.name
    renameError.value = null
    renameVisible.value = true
    return
  }
  if (command === 'duplicate') {
    void duplicate(item)
    return
  }
  if (command === 'delete') {
    void remove(item)
  }
}

async function saveRename(): Promise<void> {
  const target = renameTarget.value
  if (target == null) {
    return
  }
  renameError.value = null
  if (renameName.value === '') {
    renameError.value = '画面名称不能为空'
    return
  }
  if (renameName.value === target.name) {
    renameVisible.value = false
    return
  }
  saving.value = true
  try {
    await graphicApi.update(target.id, {
      name: renameName.value,
      kind: target.kind,
      equipType: target.equipType ?? null,
      draftContent: target.draftContent,
      version: target.version,
    })
    renameVisible.value = false
    ElMessage.success('画面已重命名')
    await reload()
  } catch (error) {
    renameError.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function duplicate(item: Graphic): Promise<void> {
  saving.value = true
  errorMessage.value = null
  notice.value = null
  try {
    const created = await graphicApi.create({
      name: `${item.name}（副本）`.slice(0, 128),
      kind: item.kind,
      equipType: item.equipType ?? null,
      draftContent: item.draftContent,
    })
    ElMessage.success(`已复制为「${created.name}」，草稿不会自动发布`)
    await reload()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function remove(item: Graphic): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `确认删除画面「${item.name}」？引用该画面的导航图元将失效，已发布版本一并移除。`,
      '删除画面',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await graphicApi.remove(item.id)
    ElMessage.success('画面已删除')
    await reload()
  } catch (error) {
    errorMessage.value = toMessage(error)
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

function timeValue(value: string | undefined): number {
  if (value == null || value === '') {
    return 0
  }
  const date = new Date(value).getTime()
  return Number.isNaN(date) ? 0 : date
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

.form-hint {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--bms-text-secondary);
  line-height: 1.6;
}

.form-hint-block {
  padding-left: 92px;
}
</style>
