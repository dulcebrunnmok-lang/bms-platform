<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">资产与点位管理</h2>
        <p class="page-subtitle">统一维护空间、设备台账和采集点位，所有检索均在当前数据权限范围内执行</p>
      </div>
      <div class="toolbar">
        <el-button @click="openSpaceDialog(null)">新增空间</el-button>
        <el-button type="primary" :disabled="selectedSpaceId == null" @click="openEquipDialog()">新建设备</el-button>
      </div>
    </header>

    <ul class="stat-grid asset-stats">
      <li class="stat-card">
        <div class="stat-label">空间节点</div>
        <div class="stat-value">{{ flatSpaces.length }}<span class="stat-unit">个</span></div>
        <p class="stat-note">园区、楼栋、楼层、区域与房间</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">当前设备结果</div>
        <div class="stat-value">{{ equipmentTotal }}<span class="stat-unit">台</span></div>
        <p class="stat-note">{{ selectedSpaceName }} · 服务端分页</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">当前点位结果</div>
        <div class="stat-value">{{ pointTotal }}<span class="stat-unit">点</span></div>
        <p class="stat-note">支持编码、名称、网关与可写状态检索</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">当前空间可写点位</div>
        <div class="stat-value">{{ writablePointTotal }}<span class="stat-unit">点</span></div>
        <p class="stat-note">可下发控制指令的点位，按空间范围统计</p>
      </li>
    </ul>

    <div class="layout">
      <aside class="panel space-panel">
        <div class="panel-head">
          <div>
            <h3 class="panel-title">空间树</h3>
            <span class="panel-hint">选择节点筛选子树资产</span>
          </div>
          <el-button link type="primary" @click="loadTree">刷新</el-button>
        </div>
        <div class="panel-body tree-body">
          <el-input
            v-model="treeFilter"
            placeholder="搜索空间名称或编码"
            clearable
            size="small"
            class="tree-search"
          />
          <el-button class="all-spaces" :type="selectedSpaceId == null ? 'primary' : 'default'" plain @click="selectAllSpaces">
            全部空间
          </el-button>
          <el-tree
            v-if="tree.length > 0"
            ref="treeRef"
            :data="tree"
            node-key="id"
            highlight-current
            :props="{ label: 'name', children: 'children' }"
            :filter-node-method="filterTreeNode"
            :expand-on-click-node="false"
            @node-click="onSpaceSelect"
          >
            <template #default="{ data }">
              <span class="tree-node">
                <span class="tree-label">
                  <strong>{{ data.name }}</strong>
                  <small>{{ data.code }}</small>
                </span>
                <span class="tree-actions">
                  <el-button link size="small" title="新增子空间" @click.stop="openSpaceDialog(data)">新增</el-button>
                  <el-button link size="small" title="编辑空间" @click.stop="editSpace(data)">编辑</el-button>
                  <el-button link size="small" type="danger" title="删除空间" @click.stop="removeSpace(data)">删除</el-button>
                </span>
              </span>
            </template>
          </el-tree>
          <el-empty v-else description="暂无空间，请先新增园区节点" :image-size="72" />
        </div>
      </aside>

      <section class="panel main-panel">
        <el-tabs v-model="activeTab" class="asset-tabs">
          <el-tab-pane label="设备台账" name="equip">
            <div class="toolbar tab-toolbar">
              <el-input
                v-model="equipKeyword"
                placeholder="设备编码或名称"
                clearable
                class="filter-keyword"
                @keyup.enter="searchEquipments"
                @clear="searchEquipments"
              />
              <el-select
                v-model="equipTypeFilter"
                clearable
                filterable
                allow-create
                default-first-option
                placeholder="全部设备类型"
                class="filter-type"
                @change="searchEquipments"
              >
                <el-option v-for="type in equipTypeOptions" :key="type" :label="type" :value="type" />
              </el-select>
              <el-button type="primary" plain @click="searchEquipments">查询</el-button>
              <span class="spacer" />
              <el-button @click="openTemplateDialog" :disabled="selectedSpaceId == null">按模板创建</el-button>
              <el-button type="primary" :disabled="selectedSpaceId == null" @click="openEquipDialog()">新建设备</el-button>
            </div>
            <div class="table-meta">
              <span>空间范围：{{ selectedSpaceName }}</span>
              <span>共 {{ equipmentTotal }} 台设备</span>
            </div>
            <el-table v-loading="loadingEquip" :data="equipments" size="small" border empty-text="未找到符合条件的设备">
              <el-table-column prop="code" label="设备编码" min-width="150">
                <template #default="{ row }"><span class="mono code-strong">{{ row.code }}</span></template>
              </el-table-column>
              <el-table-column prop="name" label="设备名称" min-width="160" />
              <el-table-column prop="equipType" label="类型" width="110">
                <template #default="{ row }"><el-tag size="small" effect="plain">{{ row.equipType }}</el-tag></template>
              </el-table-column>
              <el-table-column prop="vendor" label="厂商" min-width="120" show-overflow-tooltip />
              <el-table-column prop="model" label="型号" min-width="120" show-overflow-tooltip />
              <el-table-column label="额定功率" width="110" align="right">
                <template #default="{ row }">{{ row.ratedPowerKw == null ? '—' : `${row.ratedPowerKw} kW` }}</template>
              </el-table-column>
              <el-table-column label="操作" width="126" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="editEquipment(row)">编辑</el-button>
                  <el-button link type="danger" @click="removeEquipment(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div class="pager">
              <el-pagination
                v-model:current-page="equipPage"
                v-model:page-size="equipSize"
                :page-sizes="[20, 50, 100, 200]"
                :total="equipmentTotal"
                layout="total, sizes, prev, pager, next, jumper"
                @current-change="loadEquipments"
                @size-change="onEquipSizeChange"
              />
            </div>
          </el-tab-pane>

          <el-tab-pane label="点位定义" name="point">
            <div class="toolbar tab-toolbar">
              <el-input
                v-model="pointKeyword"
                placeholder="点位编码或名称"
                clearable
                class="filter-keyword"
                @keyup.enter="searchPoints"
                @clear="searchPoints"
              />
              <el-select v-model="gatewayFilter" clearable filterable placeholder="全部网关" class="filter-gateway" @change="searchPoints">
                <el-option v-for="gateway in gateways" :key="gateway.id" :label="gateway.name" :value="gateway.id" />
              </el-select>
              <el-select v-model="writableFilter" clearable placeholder="读写状态" class="filter-writable" @change="searchPoints">
                <el-option label="允许写入" :value="true" />
                <el-option label="只读" :value="false" />
              </el-select>
              <el-button type="primary" plain @click="searchPoints">查询</el-button>
              <el-button @click="resetPointFilters">重置</el-button>
              <span class="spacer" />
              <el-upload :auto-upload="false" :show-file-list="false" accept=".xlsx" :on-change="onImportChange">
                <el-button :loading="importLoading">导入 Excel</el-button>
              </el-upload>
              <el-button :loading="exporting" @click="exportPoints">导出 Excel</el-button>
              <el-button type="primary" @click="openPointDialog()">新建点位</el-button>
            </div>
            <div class="table-meta">
              <span>空间范围：{{ selectedSpaceName }}</span>
              <span>共 {{ pointTotal }} 个点位</span>
            </div>
            <el-table v-loading="loadingPoint" :data="points" size="small" border empty-text="未找到符合条件的点位">
              <el-table-column prop="code" label="点位编码" min-width="160">
                <template #default="{ row }"><span class="mono code-strong">{{ row.code }}</span></template>
              </el-table-column>
              <el-table-column prop="name" label="点位名称" min-width="170" show-overflow-tooltip />
              <el-table-column label="来源" width="100">
                <template #default="{ row }">
                  <el-tag size="small" :type="row.sourceType === 'FIELD' ? 'primary' : row.sourceType === 'VIRTUAL' ? 'warning' : 'info'" effect="plain">
                    {{ sourceTypeLabel(row.sourceType) }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="值 / 单位" width="120">
                <template #default="{ row }">{{ row.valueType }}<span v-if="row.unit" class="unit-text"> · {{ row.unit }}</span></template>
              </el-table-column>
              <el-table-column label="语义键" min-width="190" show-overflow-tooltip>
                <template #default="{ row }"><span :class="row.semanticKey ? 'mono' : 'empty-inline'">{{ row.semanticKey || '未配置' }}</span></template>
              </el-table-column>
              <el-table-column label="读写" width="86" align="center">
                <template #default="{ row }">
                  <el-tag :type="row.writable ? 'warning' : 'info'" size="small">{{ row.writable ? '可写' : '只读' }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="状态" width="80" align="center">
                <template #default="{ row }">
                  <el-tag :type="row.enabled === false ? 'info' : 'success'" size="small">{{ row.enabled === false ? '停用' : '启用' }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="126" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="editPoint(row)">编辑</el-button>
                  <el-button link type="danger" @click="removePoint(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
            <div class="pager">
              <el-pagination
                v-model:current-page="pointPage"
                v-model:page-size="pointSize"
                :page-sizes="[20, 50, 100, 200]"
                :total="pointTotal"
                layout="total, sizes, prev, pager, next, jumper"
                @current-change="loadPoints"
                @size-change="onPointSizeChange"
              />
            </div>
          </el-tab-pane>
        </el-tabs>
      </section>
    </div>

    <el-dialog v-model="spaceDialog" :title="spaceForm.id == null ? '新增空间' : '编辑空间'" width="480px">
      <el-form :model="spaceForm" label-width="88px">
        <el-form-item label="类型" required>
          <el-select v-model="spaceForm.type" style="width: 100%">
            <el-option v-for="item in spaceTypes" :key="item.value" :label="item.label" :value="item.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="编码" required><el-input v-model="spaceForm.code" placeholder="如 B1-F1-R101" /></el-form-item>
        <el-form-item label="名称" required><el-input v-model="spaceForm.name" placeholder="如 一层 101 室" /></el-form-item>
        <el-form-item label="上级空间">
          <el-select v-model="spaceForm.parentId" clearable placeholder="不选表示根节点" style="width: 100%">
            <el-option v-for="node in parentCandidates" :key="node.id" :label="spaceLabel(node)" :value="node.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="面积（m²）"><el-input-number v-model="spaceForm.areaM2" :min="0" :precision="2" style="width: 100%" /></el-form-item>
        <el-form-item label="楼层号"><el-input v-model="spaceForm.floorNo" placeholder="如 1、-1" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="spaceDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveSpace">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="equipDialog" :title="equipTitle" width="600px">
      <el-form :model="equipForm" label-width="108px">
        <el-form-item v-if="equipForm.id == null" label="创建方式">
          <el-radio-group v-model="equipMode">
            <el-radio-button label="blank">手工填写</el-radio-button>
            <el-radio-button label="template">按模板生成点位</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="equipMode === 'template' && equipForm.id == null" label="设备模板" required>
          <el-select v-model="equipForm.templateId" style="width: 100%">
            <el-option v-for="template in templates" :key="template.id" :label="`${template.name}（${template.equipType}）`" :value="template.id" />
          </el-select>
          <span class="field-help">模板会自动生成标准点位骨架并计算语义标签</span>
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="12"><el-form-item label="设备编码" required><el-input v-model="equipForm.code" placeholder="如 AHU-1" /></el-form-item></el-col>
          <el-col :span="12"><el-form-item label="设备名称" required><el-input v-model="equipForm.name" placeholder="如 一层空调箱" /></el-form-item></el-col>
        </el-row>
        <el-form-item label="所属空间" required>
          <el-select v-model="equipForm.spaceId" filterable style="width: 100%">
            <el-option v-for="node in flatSpaces" :key="node.id" :label="spaceLabel(node)" :value="node.id" />
          </el-select>
        </el-form-item>
        <template v-if="equipMode === 'blank' || equipForm.id != null">
          <el-form-item label="设备类型" required>
            <el-input v-model="equipForm.equipType" placeholder="使用标准标签，如 ahu、chiller、fan" />
          </el-form-item>
          <el-row :gutter="12">
            <el-col :span="12"><el-form-item label="厂商"><el-input v-model="equipForm.vendor" /></el-form-item></el-col>
            <el-col :span="12"><el-form-item label="型号"><el-input v-model="equipForm.model" /></el-form-item></el-col>
            <el-col :span="12"><el-form-item label="序列号"><el-input v-model="equipForm.serialNo" /></el-form-item></el-col>
            <el-col :span="12"><el-form-item label="安装日期"><el-date-picker v-model="equipForm.installDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" /></el-form-item></el-col>
          </el-row>
          <el-form-item label="额定功率（kW）"><el-input-number v-model="equipForm.ratedPowerKw" :min="0" :precision="2" style="width: 100%" /></el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="equipDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveEquipment">保存</el-button>
      </template>
    </el-dialog>

    <PointEditorDrawer
      v-model="pointDrawer"
      :point="editingPoint"
      :spaces="flatSpaces"
      :default-space-id="selectedSpaceId"
      @saved="onPointSaved"
    />

    <el-dialog v-model="importDialog" title="点位导入校验" width="720px" :close-on-click-modal="false">
      <template v-if="importReport != null">
        <el-alert
          :title="importReport.invalidCount > 0 ? '文件存在异常行，确认后仅导入合法数据' : '文件校验通过，可以提交导入'"
          :type="importReport.invalidCount > 0 ? 'warning' : 'success'"
          :closable="false"
          show-icon
        />
        <div class="import-file">{{ importFileName }}</div>
        <div class="import-stats">
          <div><span>总行数</span><strong>{{ importReport.total }}</strong></div>
          <div class="valid"><span>合法</span><strong>{{ importReport.validCount }}</strong></div>
          <div class="invalid"><span>异常</span><strong>{{ importReport.invalidCount }}</strong></div>
        </div>
        <el-table v-if="importReport.errors.length > 0" :data="importReport.errors" size="small" border max-height="320">
          <el-table-column prop="row" label="行号" width="80" />
          <el-table-column prop="field" label="字段" width="150" />
          <el-table-column prop="message" label="异常原因" min-width="300" show-overflow-tooltip />
        </el-table>
        <p v-else class="import-success">未发现字段、引用或协议地址错误。</p>
      </template>
      <template #footer>
        <span class="import-note">导入令牌 30 分钟内有效，且只能提交一次</span>
        <el-button @click="importDialog = false">取消</el-button>
        <el-button type="primary" :loading="committing" :disabled="importReport == null || importReport.validCount === 0" @click="confirmImport">
          确认导入 {{ importReport?.validCount ?? 0 }} 行
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox, ElTree } from 'element-plus'
import type { UploadFile } from 'element-plus'

import { assetApi } from '@/api/assets'
import {
  assetAdminApi,
  type EquipTemplate,
  type Equipment,
  type Gateway,
  type ImportReport,
  type Point,
  type SpaceNode,
} from '@/api/assetAdmin'
import { getAccessToken, getProjectId } from '@/api/session'
import PointEditorDrawer from '../components/PointEditorDrawer.vue'

const spaceTypes = [
  { value: 'SITE', label: '园区' },
  { value: 'BUILDING', label: '建筑' },
  { value: 'FLOOR', label: '楼层' },
  { value: 'ZONE', label: '区域' },
  { value: 'ROOM', label: '房间' },
]

const tree = ref<SpaceNode[]>([])
const treeRef = ref<InstanceType<typeof ElTree> | null>(null)
const treeFilter = ref('')
const selectedSpaceId = ref<string | null>(null)
const equipments = ref<Equipment[]>([])
const points = ref<Point[]>([])
const templates = ref<EquipTemplate[]>([])
const gateways = ref<Gateway[]>([])
const activeTab = ref('equip')
const equipKeyword = ref('')
const equipTypeFilter = ref('')
const pointKeyword = ref('')
const writableFilter = ref<boolean | null>(null)
const gatewayFilter = ref<string | null>(null)
const equipmentTotal = ref(0)
const pointTotal = ref(0)
const writablePointTotal = ref(0)
const equipPage = ref(1)
const pointPage = ref(1)
const equipSize = ref(20)
const pointSize = ref(20)
const loadingEquip = ref(false)
const loadingPoint = ref(false)
const saving = ref(false)
const importLoading = ref(false)
const exporting = ref(false)
const committing = ref(false)

const spaceDialog = ref(false)
const equipDialog = ref(false)
const pointDrawer = ref(false)
const importDialog = ref(false)
const importReport = ref<ImportReport | null>(null)
const importFileName = ref('')
const editingPoint = ref<Point | null>(null)
const editingEquipment = ref<Equipment | null>(null)
const editingSpace = ref<SpaceNode | null>(null)
const equipMode = ref<'blank' | 'template'>('blank')

const spaceForm = reactive({
  id: null as string | null,
  type: 'BUILDING',
  code: '',
  name: '',
  parentId: null as string | null,
  areaM2: null as number | null,
  floorNo: '',
  version: null as number | null,
})

const equipForm = reactive({
  id: null as string | null,
  templateId: null as string | null,
  code: '',
  name: '',
  equipType: '',
  spaceId: null as string | null,
  vendor: '',
  model: '',
  serialNo: '',
  installDate: null as string | null,
  ratedPowerKw: null as number | null,
  version: null as number | null,
})

const equipTitle = computed(() => {
  if (equipForm.id != null) return '编辑设备'
  return equipMode.value === 'template' ? '按模板创建设备' : '新建设备'
})
const selectedSpaceName = computed(() => findSpace(tree.value, selectedSpaceId.value)?.name ?? '全部空间')
const flatSpaces = computed(() => flatten(tree.value))
const parentCandidates = computed(() => flatSpaces.value.filter((node) => node.id !== spaceForm.id))
const equipTypeOptions = computed(() =>
  [...new Set(templates.value.map((template) => template.equipType).filter((type) => type !== ''))].sort(),
)

watch(treeFilter, (value) => {
  treeRef.value?.filter(value.trim())
})

function filterTreeNode(value: string, data: Record<string, unknown>): boolean {
  if (value === '') {
    return true
  }
  const keyword = value.toLowerCase()
  return `${String(data.name ?? '')} ${String(data.code ?? '')}`.toLowerCase().includes(keyword)
}

function flatten(nodes: SpaceNode[]): SpaceNode[] {
  const result: SpaceNode[] = []
  const walk = (list: SpaceNode[]): void => {
    for (const node of list) {
      result.push(node)
      if (node.children != null) walk(node.children)
    }
  }
  walk(nodes)
  return result
}

function findSpace(nodes: SpaceNode[], id: string | null): SpaceNode | null {
  if (id == null) return null
  for (const node of nodes) {
    if (node.id === id) return node
    const hit = findSpace(node.children ?? [], id)
    if (hit != null) return hit
  }
  return null
}

function spaceLabel(space: SpaceNode): string {
  return `${space.code} · ${space.name}`
}

function sourceTypeLabel(value: string): string {
  return { FIELD: '现场采集', VIRTUAL: '计算点', MANUAL: '人工录入', EXTERNAL: '外部数据' }[value] ?? value
}

function errorText(error: unknown): string {
  return error instanceof Error ? error.message : '操作失败'
}

async function loadTree(): Promise<void> {
  try {
    tree.value = (await assetApi.spaceTree()) as unknown as SpaceNode[]
    if (selectedSpaceId.value != null && findSpace(tree.value, selectedSpaceId.value) == null) selectedSpaceId.value = null
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

async function loadEquipments(): Promise<void> {
  loadingEquip.value = true
  try {
    const result = await assetApi.listEquipments({
      keyword: equipKeyword.value.trim() || undefined,
      spaceId: selectedSpaceId.value ?? undefined,
      equipType: equipTypeFilter.value.trim() || undefined,
      page: equipPage.value,
      size: equipSize.value,
    })
    equipments.value = result.items as unknown as Equipment[]
    equipmentTotal.value = result.total
    if (result.items.length === 0 && equipPage.value > 1 && result.total > 0) {
      equipPage.value = Math.max(1, Math.ceil(result.total / equipSize.value))
      await loadEquipments()
    }
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    loadingEquip.value = false
  }
}

async function loadPoints(): Promise<void> {
  loadingPoint.value = true
  try {
    const [result, writable] = await Promise.all([
      assetApi.listPoints({
        keyword: pointKeyword.value.trim() || undefined,
        spaceId: selectedSpaceId.value ?? undefined,
        gatewayId: gatewayFilter.value ?? undefined,
        writable: writableFilter.value ?? undefined,
        page: pointPage.value,
        size: pointSize.value,
      }),
      assetApi.listPoints({
        spaceId: selectedSpaceId.value ?? undefined,
        writable: true,
        page: 1,
        size: 1,
      }),
    ])
    points.value = result.items as unknown as Point[]
    pointTotal.value = result.total
    writablePointTotal.value = writable.total
    if (result.items.length === 0 && pointPage.value > 1 && result.total > 0) {
      pointPage.value = Math.max(1, Math.ceil(result.total / pointSize.value))
      await loadPoints()
    }
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    loadingPoint.value = false
  }
}

async function loadTemplates(): Promise<void> {
  try {
    templates.value = (await assetApi.listEquipTemplates()) as unknown as EquipTemplate[]
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

async function loadGateways(): Promise<void> {
  try {
    gateways.value = (await assetApi.listGateways()) as unknown as Gateway[]
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

function searchEquipments(): void {
  equipPage.value = 1
  void loadEquipments()
}

function searchPoints(): void {
  pointPage.value = 1
  void loadPoints()
}

function resetPointFilters(): void {
  pointKeyword.value = ''
  writableFilter.value = null
  gatewayFilter.value = null
  searchPoints()
}

function onEquipSizeChange(): void {
  equipPage.value = 1
  void loadEquipments()
}

function onPointSizeChange(): void {
  pointPage.value = 1
  void loadPoints()
}

function onSpaceSelect(data: SpaceNode): void {
  selectedSpaceId.value = data.id
  equipPage.value = 1
  pointPage.value = 1
  void Promise.all([loadEquipments(), loadPoints()])
}

function selectAllSpaces(): void {
  selectedSpaceId.value = null
  equipPage.value = 1
  pointPage.value = 1
  void Promise.all([loadEquipments(), loadPoints()])
}

async function reloadAll(): Promise<void> {
  await loadTree()
  await Promise.all([loadEquipments(), loadPoints()])
}

function openSpaceDialog(parent: SpaceNode | null): void {
  editingSpace.value = null
  spaceForm.id = null
  spaceForm.type = parent == null ? 'SITE' : 'ROOM'
  spaceForm.code = ''
  spaceForm.name = ''
  spaceForm.parentId = parent?.id ?? null
  spaceForm.areaM2 = null
  spaceForm.floorNo = parent?.floorNo ?? ''
  spaceForm.version = null
  spaceDialog.value = true
}

function editSpace(node: SpaceNode): void {
  editingSpace.value = node
  spaceForm.id = node.id
  spaceForm.type = node.type
  spaceForm.code = node.code
  spaceForm.name = node.name
  spaceForm.parentId = node.parentId ?? null
  spaceForm.areaM2 = node.areaM2 ?? null
  spaceForm.floorNo = node.floorNo ?? ''
  spaceForm.version = node.version ?? null
  spaceDialog.value = true
}

async function saveSpace(): Promise<void> {
  if (spaceForm.code.trim() === '' || spaceForm.name.trim() === '') {
    ElMessage.warning('请填写编码与名称')
    return
  }
  saving.value = true
  try {
    const body = {
      type: spaceForm.type,
      code: spaceForm.code.trim(),
      name: spaceForm.name.trim(),
      parentId: spaceForm.parentId,
      sortNo: editingSpace.value?.sortNo,
      areaM2: spaceForm.areaM2,
      usageType: editingSpace.value?.usageType,
      floorNo: spaceForm.floorNo === '' ? null : spaceForm.floorNo,
      markers: editingSpace.value?.markers,
      tagValues: editingSpace.value?.tagValues,
      version: spaceForm.version,
    }
    if (spaceForm.id == null) await assetAdminApi.createSpace(body)
    else await assetAdminApi.updateSpace(spaceForm.id, body)
    spaceDialog.value = false
    ElMessage.success('空间已保存')
    await reloadAll()
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    saving.value = false
  }
}

async function removeSpace(node: SpaceNode): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除空间「${node.name}」？存在子空间或关联设备时系统将拒绝删除。`, '删除确认', { type: 'warning' })
    await assetAdminApi.deleteSpace(node.id)
    ElMessage.success('空间已删除')
    await reloadAll()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error(errorText(error))
  }
}

function openEquipDialog(): void {
  editingEquipment.value = null
  equipMode.value = 'blank'
  equipForm.id = null
  equipForm.templateId = templates.value[0]?.id ?? null
  equipForm.code = ''
  equipForm.name = ''
  equipForm.equipType = ''
  equipForm.spaceId = selectedSpaceId.value
  equipForm.vendor = ''
  equipForm.model = ''
  equipForm.serialNo = ''
  equipForm.installDate = null
  equipForm.ratedPowerKw = null
  equipForm.version = null
  equipDialog.value = true
}

function openTemplateDialog(): void {
  openEquipDialog()
  equipMode.value = 'template'
}

function editEquipment(row: Equipment): void {
  editingEquipment.value = row
  equipMode.value = 'blank'
  equipForm.id = row.id
  equipForm.templateId = row.templateId ?? null
  equipForm.code = row.code
  equipForm.name = row.name
  equipForm.equipType = row.equipType
  equipForm.spaceId = row.spaceId ?? selectedSpaceId.value
  equipForm.vendor = row.vendor ?? ''
  equipForm.model = row.model ?? ''
  equipForm.serialNo = row.serialNo ?? ''
  equipForm.installDate = row.installDate ?? null
  equipForm.ratedPowerKw = row.ratedPowerKw ?? null
  equipForm.version = row.version ?? null
  equipDialog.value = true
}

async function saveEquipment(): Promise<void> {
  if (equipForm.code.trim() === '' || equipForm.name.trim() === '') {
    ElMessage.warning('请填写设备编码与名称')
    return
  }
  if (equipForm.spaceId == null) {
    ElMessage.warning('请选择所属空间')
    return
  }
  if (equipMode.value === 'blank' && equipForm.equipType.trim() === '') {
    ElMessage.warning('请填写设备类型')
    return
  }
  if (equipForm.id == null && equipMode.value === 'template' && equipForm.templateId == null) {
    ElMessage.warning('请选择设备模板')
    return
  }
  saving.value = true
  try {
    if (equipForm.id == null && equipMode.value === 'template') {
      await assetAdminApi.createEquipmentFromTemplate({
        templateId: equipForm.templateId!,
        code: equipForm.code.trim(),
        name: equipForm.name.trim(),
        spaceId: equipForm.spaceId,
      })
    } else {
      const body = {
        code: equipForm.code.trim(),
        name: equipForm.name.trim(),
        equipType: equipForm.equipType.trim(),
        templateId: equipForm.templateId,
        spaceId: equipForm.spaceId,
        parentId: editingEquipment.value?.parentId ?? null,
        vendor: emptyToNull(equipForm.vendor),
        model: emptyToNull(equipForm.model),
        serialNo: emptyToNull(equipForm.serialNo),
        ratedPowerKw: equipForm.ratedPowerKw,
        installDate: equipForm.installDate,
        planX: editingEquipment.value?.planX ?? null,
        planY: editingEquipment.value?.planY ?? null,
        markers: editingEquipment.value?.markers,
        tagValues: editingEquipment.value?.tagValues,
        version: equipForm.version,
      }
      if (equipForm.id == null) await assetAdminApi.createEquipment(body)
      else await assetAdminApi.updateEquipment(equipForm.id, body)
    }
    equipDialog.value = false
    ElMessage.success('设备已保存')
    await Promise.all([loadEquipments(), loadPoints()])
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    saving.value = false
  }
}

async function removeEquipment(row: Equipment): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除设备「${row.name}」？请先确认其组成设备与关联点位已妥善处理。`, '删除确认', { type: 'warning' })
    await assetAdminApi.deleteEquipment(row.id)
    ElMessage.success('设备已删除')
    await loadEquipments()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error(errorText(error))
  }
}

function openPointDialog(): void {
  editingPoint.value = null
  pointDrawer.value = true
}

function editPoint(row: Point): void {
  editingPoint.value = row
  pointDrawer.value = true
}

async function onPointSaved(): Promise<void> {
  await loadPoints()
}

async function removePoint(row: Point): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除点位「${row.name}」？删除为软删除，点位会同时停用；关联告警与自动化策略需另行检查。`, '删除确认', { type: 'warning' })
    await assetAdminApi.deletePoint(row.id)
    ElMessage.success('点位已删除并停用')
    await loadPoints()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') ElMessage.error(errorText(error))
  }
}

async function onImportChange(file: UploadFile): Promise<void> {
  if (file.raw == null) return
  importLoading.value = true
  importReport.value = null
  importFileName.value = file.name
  try {
    importReport.value = await assetAdminApi.validateImport(file.raw)
    importDialog.value = true
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    importLoading.value = false
  }
}

async function confirmImport(): Promise<void> {
  if (importReport.value == null || committing.value) return
  committing.value = true
  try {
    const validCount = importReport.value.validCount
    await assetAdminApi.commitImport(importReport.value.importToken)
    importDialog.value = false
    ElMessage.success(`已成功导入 ${validCount} 条点位`)
    pointPage.value = 1
    await loadPoints()
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    committing.value = false
  }
}

async function exportPoints(): Promise<void> {
  exporting.value = true
  try {
    const params = new URLSearchParams()
    if (selectedSpaceId.value != null) params.set('spaceId', selectedSpaceId.value)
    const headers: Record<string, string> = {}
    const token = getAccessToken()
    if (token != null) headers.Authorization = `Bearer ${token}`
    const projectId = getProjectId()
    if (projectId != null) headers['X-Project-Id'] = projectId
    const response = await fetch(`/api/v1/points:export?${params.toString()}`, { headers, credentials: 'include' })
    if (!response.ok) throw new Error(`导出失败（HTTP ${response.status}）`)
    const blob = await response.blob()
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = `点位台账_${selectedSpaceName.value}.xlsx`
    link.click()
    URL.revokeObjectURL(url)
    ElMessage.success('点位台账已导出')
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    exporting.value = false
  }
}

function emptyToNull(value: string): string | null {
  return value.trim() === '' ? null : value.trim()
}

onMounted(async () => {
  await loadTree()
  await Promise.all([loadEquipments(), loadPoints(), loadTemplates(), loadGateways()])
})
</script>

<style scoped>
.asset-stats {
  grid-template-columns: repeat(4, minmax(0, 1fr));
}

.layout {
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.space-panel,
.main-panel {
  min-height: 560px;
}

.tree-body {
  max-height: 680px;
  overflow: auto;
  padding: 12px;
}

.all-spaces {
  width: 100%;
  margin-bottom: 10px;
}

.tree-search {
  margin-bottom: 10px;
}

.tree-node {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 6px;
  width: 100%;
  min-width: 0;
  padding-right: 2px;
}

.tree-label {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.35;
}

.tree-label strong {
  overflow: hidden;
  font-size: 13px;
  font-weight: 400;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tree-label small {
  overflow: hidden;
  font-size: 11px;
  color: var(--bms-text-muted);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tree-actions {
  display: none;
  flex-shrink: 0;
}

.tree-node:hover .tree-actions {
  display: inline-flex;
}

.asset-tabs {
  padding: 4px 16px 16px;
}

.tab-toolbar {
  margin-bottom: 12px;
}

.filter-keyword {
  width: 220px;
}

.filter-type {
  width: 170px;
}

.filter-gateway {
  width: 160px;
}

.filter-writable {
  width: 120px;
}

.table-meta {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 10px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.code-strong {
  color: var(--bms-text);
  font-weight: 600;
}

.unit-text {
  color: var(--bms-text-muted);
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 14px;
  overflow-x: auto;
}

.field-help {
  display: block;
  margin-top: 4px;
  font-size: 12px;
  color: var(--bms-text-muted);
}

.import-file {
  margin: 14px 0 10px;
  font-size: 13px;
  font-weight: 600;
}

.import-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 10px;
  margin-bottom: 14px;
}

.import-stats > div {
  padding: 12px 14px;
  background: #f8fafc;
  border: 1px solid var(--bms-border);
  border-radius: 8px;
}

.import-stats span,
.import-stats strong {
  display: block;
}

.import-stats span {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.import-stats strong {
  margin-top: 4px;
  font-size: 22px;
}

.import-stats .valid strong {
  color: var(--bms-success);
}

.import-stats .invalid strong {
  color: var(--bms-danger);
}

.import-success {
  padding: 24px 0;
  text-align: center;
  color: var(--bms-success);
}

.import-note {
  float: left;
  padding-top: 6px;
  font-size: 12px;
  color: var(--bms-text-muted);
}

@media (max-width: 1100px) {
  .layout {
    grid-template-columns: 230px minmax(0, 1fr);
  }

  .filter-keyword {
    width: 190px;
  }
}

@media (max-width: 860px) {
  .asset-stats,
  .layout {
    grid-template-columns: 1fr;
  }

  .space-panel,
  .main-panel {
    min-height: auto;
  }

  .tree-body {
    max-height: 320px;
  }
}
</style>
