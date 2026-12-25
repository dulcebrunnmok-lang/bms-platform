<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">空间与设备</h2>
        <p class="page-subtitle">维护空间树、设备台账与点位定义，变更保存后立即生效</p>
      </div>
      <div class="toolbar">
        <el-button @click="openSpaceDialog(null)">新增空间</el-button>
        <el-button type="primary" :disabled="selectedSpaceId == null" @click="openEquipDialog()">
          新建设备
        </el-button>
      </div>
    </header>

    <div class="layout">
      <aside class="panel space-panel">
        <div class="panel-head">
          <h3 class="panel-title">空间树</h3>
          <el-button link type="primary" @click="loadTree">刷新</el-button>
        </div>
        <div class="panel-body tree-body">
          <el-tree
            v-if="tree.length > 0"
            :data="tree"
            node-key="id"
            highlight-current
            :props="{ label: 'name', children: 'children' }"
            :expand-on-click-node="false"
            @node-click="onSpaceSelect"
          >
            <template #default="{ data }">
              <span class="tree-node">
                <span class="tree-label">{{ data.name }}</span>
                <span class="tree-actions">
                  <el-button link size="small" title="新增子空间" @click.stop="openSpaceDialog(data)">
                    +
                  </el-button>
                  <el-button link size="small" title="编辑" @click.stop="editSpace(data)">改</el-button>
                  <el-button
                    link
                    size="small"
                    type="danger"
                    title="删除"
                    @click.stop="removeSpace(data)"
                  >
                    删
                  </el-button>
                </span>
              </span>
            </template>
          </el-tree>
          <p v-else class="empty">暂无空间，请先新增园区节点</p>
        </div>
      </aside>

      <section class="panel main-panel">
        <el-tabs v-model="activeTab" class="asset-tabs">
          <el-tab-pane label="设备" name="equip">
            <div class="toolbar tab-toolbar">
              <el-input
                v-model="equipKeyword"
                placeholder="按编码或名称筛选"
                clearable
                style="width: 220px"
              />
              <span class="hint">当前空间：{{ selectedSpaceName }}</span>
              <span class="spacer" />
              <el-button @click="loadEquipments">刷新</el-button>
              <el-button type="primary" :disabled="selectedSpaceId == null" @click="openEquipDialog()">
                新建设备
              </el-button>
              <el-button :disabled="selectedSpaceId == null" @click="openTemplateDialog">
                按模板创建
              </el-button>
            </div>
            <el-table
              v-loading="loadingEquip"
              :data="filteredEquipments"
              size="small"
              border
              empty-text="该空间暂无设备"
            >
              <el-table-column prop="code" label="编码" width="150" />
              <el-table-column prop="name" label="名称" min-width="160" />
              <el-table-column prop="equipType" label="类型" width="120" />
              <el-table-column prop="vendor" label="厂商" width="120" />
              <el-table-column prop="model" label="型号" width="120" />
              <el-table-column label="操作" width="130" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="editEquipment(row)">编辑</el-button>
                  <el-button link type="danger" @click="removeEquipment(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="点位" name="point">
            <div class="toolbar tab-toolbar">
              <el-input
                v-model="pointKeyword"
                placeholder="按编码或名称筛选"
                clearable
                style="width: 220px"
              />
              <span class="hint">当前空间：{{ selectedSpaceName }}</span>
              <span class="spacer" />
              <el-button @click="loadPoints">刷新</el-button>
              <el-upload
                :auto-upload="false"
                :show-file-list="false"
                accept=".xlsx"
                :on-change="onImportChange"
              >
                <el-button>导入 Excel</el-button>
              </el-upload>
              <el-button @click="exportPoints">导出 Excel</el-button>
              <el-button type="primary" :disabled="selectedSpaceId == null" @click="openPointDialog()">
                新建点位
              </el-button>
            </div>
            <el-table
              v-loading="loadingPoint"
              :data="filteredPoints"
              size="small"
              border
              empty-text="该空间暂无点位"
            >
              <el-table-column prop="code" label="编码" width="180" />
              <el-table-column prop="name" label="名称" min-width="150" />
              <el-table-column prop="valueType" label="值类型" width="90" />
              <el-table-column prop="unit" label="单位" width="80" />
              <el-table-column label="可写" width="70">
                <template #default="{ row }">{{ row.writable ? '是' : '否' }}</template>
              </el-table-column>
              <el-table-column label="启用" width="70">
                <template #default="{ row }">{{ row.enabled === false ? '停用' : '启用' }}</template>
              </el-table-column>
              <el-table-column label="操作" width="130" fixed="right">
                <template #default="{ row }">
                  <el-button link type="primary" @click="editPoint(row)">编辑</el-button>
                  <el-button link type="danger" @click="removePoint(row)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>
        </el-tabs>
      </section>
    </div>

    <el-dialog v-model="spaceDialog" :title="spaceForm.id == null ? '新增空间' : '编辑空间'" width="460px">
      <el-form :model="spaceForm" label-width="88px">
        <el-form-item label="类型" required>
          <el-select v-model="spaceForm.type" style="width: 100%">
            <el-option
              v-for="item in spaceTypes"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="编码" required>
          <el-input v-model="spaceForm.code" placeholder="如 B1-F1-R101" />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="spaceForm.name" placeholder="如 一层 101 室" />
        </el-form-item>
        <el-form-item label="上级空间">
          <el-select v-model="spaceForm.parentId" clearable placeholder="不选表示根节点" style="width: 100%">
            <el-option
              v-for="node in parentCandidates"
              :key="node.id"
              :label="node.path ?? node.name"
              :value="node.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="面积(m²)">
          <el-input-number v-model="spaceForm.areaM2" :min="0" :precision="2" style="width: 100%" />
        </el-form-item>
        <el-form-item label="楼层号">
          <el-input v-model="spaceForm.floorNo" placeholder="如 F1" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="spaceDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveSpace">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="equipDialog" :title="equipTitle" width="520px">
      <el-form :model="equipForm" label-width="96px">
        <el-form-item label="创建方式" v-if="equipForm.id == null">
          <el-radio-group v-model="equipMode">
            <el-radio-button label="blank">手工填写</el-radio-button>
            <el-radio-button label="template">按模板生成点位</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="equipMode === 'template' && equipForm.id == null" label="设备模板" required>
          <el-select v-model="equipForm.templateId" style="width: 100%">
            <el-option
              v-for="template in templates"
              :key="template.id"
              :label="`${template.name}（${template.equipType}）`"
              :value="template.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="编码" required>
          <el-input v-model="equipForm.code" placeholder="如 AHU-1" />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="equipForm.name" placeholder="如 一层空调箱" />
        </el-form-item>
        <el-form-item label="设备类型" required>
          <el-input v-model="equipForm.equipType" placeholder="如 AHU" />
        </el-form-item>
        <el-form-item label="所属空间" required>
          <el-select v-model="equipForm.spaceId" style="width: 100%">
            <el-option
              v-for="node in flatSpaces"
              :key="node.id"
              :label="node.path ?? node.name"
              :value="node.id"
            />
          </el-select>
        </el-form-item>
        <template v-if="equipMode === 'blank' || equipForm.id != null">
          <el-form-item label="厂商">
            <el-input v-model="equipForm.vendor" />
          </el-form-item>
          <el-form-item label="型号">
            <el-input v-model="equipForm.model" />
          </el-form-item>
          <el-form-item label="额定功率(kW)">
            <el-input-number v-model="equipForm.ratedPowerKw" :min="0" :precision="2" style="width: 100%" />
          </el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="equipDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveEquipment">保存</el-button>
      </template>
    </el-dialog>

    <el-drawer v-model="pointDrawer" :title="pointForm.id == null ? '新建点位' : '编辑点位'" size="520px">
      <el-form :model="pointForm" label-width="96px">
        <el-form-item label="编码" required>
          <el-input v-model="pointForm.code" placeholder="如 AHU1_RAT" />
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="pointForm.name" placeholder="如 回风温度" />
        </el-form-item>
        <el-form-item label="来源" required>
          <el-select v-model="pointForm.sourceType" style="width: 100%">
            <el-option label="现场采集" value="FIELD" />
            <el-option label="计算点" value="VIRTUAL" />
            <el-option label="人工录入" value="MANUAL" />
            <el-option label="外部数据" value="EXTERNAL" />
          </el-select>
        </el-form-item>
        <el-form-item label="值类型" required>
          <el-select v-model="pointForm.valueType" style="width: 100%">
            <el-option label="模拟量" value="ANALOG" />
            <el-option label="数字量" value="DIGITAL" />
            <el-option label="枚举" value="ENUM" />
            <el-option label="累计量" value="ACCUM" />
          </el-select>
        </el-form-item>
        <el-form-item label="单位">
          <el-input v-model="pointForm.unit" placeholder="如 degC" />
        </el-form-item>
        <el-form-item label="精度">
          <el-input-number v-model="pointForm.precision" :min="0" :max="6" style="width: 100%" />
        </el-form-item>
        <el-form-item label="允许写入">
          <el-switch v-model="pointForm.writable" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="pointForm.enabled" />
        </el-form-item>
        <el-form-item label="计算表达式">
          <el-input
            v-model="pointForm.expression"
            type="textarea"
            :rows="2"
            placeholder="仅计算点使用，如 p1+p2"
          />
        </el-form-item>
        <el-form-item label="采集地址">
          <el-input
            v-model="pointAddressText"
            type="textarea"
            :rows="3"
            placeholder='JSON，如 {"objectType":"analogInput","instance":1,"property":"presentValue"}'
          />
        </el-form-item>
        <el-form-item label="标签值">
          <el-input
            v-model="pointTagValuesText"
            type="textarea"
            :rows="2"
            placeholder='JSON，如 {"medium":"air"}'
          />
        </el-form-item>
        <el-form-item label="标签标记">
          <el-input v-model="pointMarkersText" placeholder="逗号分隔，如 temp,air" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pointDrawer = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="savePoint">保存</el-button>
      </template>
    </el-drawer>

    <el-dialog v-model="importDialog" title="导入校验结果" width="620px">
      <template v-if="importReport != null">
        <p class="import-summary">
          共 {{ importReport.total }} 行，合法 {{ importReport.validCount }} 行，异常
          {{ importReport.invalidCount }} 行
        </p>
        <el-table
          v-if="importReport.errors.length > 0"
          :data="importReport.errors"
          size="small"
          border
          max-height="320"
        >
          <el-table-column prop="row" label="行号" width="80" />
          <el-table-column prop="field" label="字段" width="140" />
          <el-table-column prop="message" label="原因" min-width="240" />
        </el-table>
      </template>
      <template #footer>
        <el-button @click="importDialog = false">关闭</el-button>
        <el-button
          type="primary"
          :disabled="importReport == null || importReport.validCount === 0"
          @click="confirmImport"
        >
          确认导入 {{ importReport?.validCount ?? 0 }} 行
        </el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { UploadFile } from 'element-plus'

import { assetApi } from '@/api/assets'
import {
  assetAdminApi,
  type EquipTemplate,
  type Equipment,
  type ImportReport,
  type Point,
  type SpaceNode,
} from '@/api/assetAdmin'
import { getAccessToken, getProjectId } from '@/api/session'

const spaceTypes = [
  { value: 'SITE', label: '园区' },
  { value: 'BUILDING', label: '建筑' },
  { value: 'FLOOR', label: '楼层' },
  { value: 'ZONE', label: '区域' },
  { value: 'ROOM', label: '房间' },
]

const tree = ref<SpaceNode[]>([])
const selectedSpaceId = ref<string | null>(null)
const equipments = ref<Equipment[]>([])
const points = ref<Point[]>([])
const templates = ref<EquipTemplate[]>([])
const activeTab = ref('equip')
const equipKeyword = ref('')
const pointKeyword = ref('')
const loadingEquip = ref(false)
const loadingPoint = ref(false)
const saving = ref(false)

const spaceDialog = ref(false)
const equipDialog = ref(false)
const pointDrawer = ref(false)
const importDialog = ref(false)
const importReport = ref<ImportReport | null>(null)
const equipMode = ref<'blank' | 'template'>('blank')

const spaceForm = reactive<{
  id: string | null
  type: string
  code: string
  name: string
  parentId: string | null
  areaM2: number | null
  floorNo: string
  version: number | null
}>({
  id: null,
  type: 'BUILDING',
  code: '',
  name: '',
  parentId: null,
  areaM2: null,
  floorNo: '',
  version: null,
})

const equipForm = reactive<{
  id: string | null
  templateId: string | null
  code: string
  name: string
  equipType: string
  spaceId: string | null
  vendor: string
  model: string
  ratedPowerKw: number | null
  version: number | null
}>({
  id: null,
  templateId: null,
  code: '',
  name: '',
  equipType: '',
  spaceId: null,
  vendor: '',
  model: '',
  ratedPowerKw: null,
  version: null,
})

const pointForm = reactive<{
  id: string | null
  code: string
  name: string
  sourceType: string
  valueType: string
  unit: string
  precision: number | null
  writable: boolean
  enabled: boolean
  expression: string
  version: number | null
}>({
  id: null,
  code: '',
  name: '',
  sourceType: 'FIELD',
  valueType: 'ANALOG',
  unit: '',
  precision: null,
  writable: false,
  enabled: true,
  expression: '',
  version: null,
})

const pointAddressText = ref('')
const pointTagValuesText = ref('')
const pointMarkersText = ref('')

const equipTitle = computed(() => {
  if (equipForm.id != null) {
    return '编辑设备'
  }
  return equipMode.value === 'template' ? '按模板创建设备' : '新建设备'
})

const selectedSpaceName = computed(
  () => findSpace(tree.value, selectedSpaceId.value)?.name ?? '全部空间',
)

const filteredEquipments = computed(() => {
  const keyword = equipKeyword.value.trim().toLowerCase()
  if (keyword === '') {
    return equipments.value
  }
  return equipments.value.filter(
    (item) =>
      item.code.toLowerCase().includes(keyword) || item.name.toLowerCase().includes(keyword),
  )
})

const filteredPoints = computed(() => {
  const keyword = pointKeyword.value.trim().toLowerCase()
  if (keyword === '') {
    return points.value
  }
  return points.value.filter(
    (item) =>
      item.code.toLowerCase().includes(keyword) || item.name.toLowerCase().includes(keyword),
  )
})

const flatSpaces = computed(() => flatten(tree.value))

const parentCandidates = computed(() =>
  flatSpaces.value.filter((node) => node.id !== spaceForm.id),
)

function flatten(nodes: SpaceNode[]): SpaceNode[] {
  const result: SpaceNode[] = []
  const walk = (list: SpaceNode[]): void => {
    for (const node of list) {
      result.push(node)
      if (node.children != null && node.children.length > 0) {
        walk(node.children)
      }
    }
  }
  walk(nodes)
  return result
}

function findSpace(nodes: SpaceNode[], id: string | null): SpaceNode | null {
  if (id == null) {
    return null
  }
  for (const node of nodes) {
    if (node.id === id) {
      return node
    }
    const hit = findSpace(node.children ?? [], id)
    if (hit != null) {
      return hit
    }
  }
  return null
}

function errorText(error: unknown): string {
  if (error instanceof Error) {
    return error.message
  }
  return '操作失败'
}

async function loadTree(): Promise<void> {
  try {
    tree.value = (await assetApi.spaceTree()) as unknown as SpaceNode[]
    if (selectedSpaceId.value != null && findSpace(tree.value, selectedSpaceId.value) == null) {
      selectedSpaceId.value = null
    }
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

async function loadEquipments(): Promise<void> {
  loadingEquip.value = true
  try {
    const page = await assetApi.listEquipments({
      spaceId: selectedSpaceId.value ?? undefined,
      page: 1,
      size: 200,
    })
    equipments.value = page.items
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    loadingEquip.value = false
  }
}

async function loadPoints(): Promise<void> {
  loadingPoint.value = true
  try {
    const page = await assetApi.listPoints({
      spaceId: selectedSpaceId.value ?? undefined,
      page: 1,
      size: 200,
    })
    points.value = page.items
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    loadingPoint.value = false
  }
}

async function loadTemplates(): Promise<void> {
  try {
    templates.value = await assetApi.listEquipTemplates()
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

function onSpaceSelect(data: SpaceNode): void {
  selectedSpaceId.value = data.id
  void loadEquipments()
  void loadPoints()
}

async function reloadAll(): Promise<void> {
  await loadTree()
  await loadEquipments()
  await loadPoints()
}

function openSpaceDialog(parent: SpaceNode | null): void {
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
      areaM2: spaceForm.areaM2,
      floorNo: spaceForm.floorNo === '' ? null : spaceForm.floorNo,
      version: spaceForm.version,
    }
    if (spaceForm.id == null) {
      await assetAdminApi.createSpace(body)
    } else {
      await assetAdminApi.updateSpace(spaceForm.id, body)
    }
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
    await ElMessageBox.confirm(`确认删除空间「${node.name}」？子空间与关联设备需先处理。`, '删除确认', {
      type: 'warning',
    })
    await assetAdminApi.deleteSpace(node.id)
    ElMessage.success('已删除')
    await reloadAll()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(errorText(error))
    }
  }
}

function openEquipDialog(): void {
  equipMode.value = 'blank'
  equipForm.id = null
  equipForm.templateId = templates.value[0]?.id ?? null
  equipForm.code = ''
  equipForm.name = ''
  equipForm.equipType = ''
  equipForm.spaceId = selectedSpaceId.value
  equipForm.vendor = ''
  equipForm.model = ''
  equipForm.ratedPowerKw = null
  equipForm.version = null
  equipDialog.value = true
}

function openTemplateDialog(): void {
  openEquipDialog()
  equipMode.value = 'template'
}

function editEquipment(row: Equipment): void {
  equipMode.value = 'blank'
  equipForm.id = row.id
  equipForm.templateId = row.templateId ?? null
  equipForm.code = row.code
  equipForm.name = row.name
  equipForm.equipType = row.equipType
  equipForm.spaceId = row.spaceId ?? selectedSpaceId.value
  equipForm.vendor = row.vendor ?? ''
  equipForm.model = row.model ?? ''
  equipForm.ratedPowerKw = row.ratedPowerKw ?? null
  equipForm.version = row.version ?? null
  equipDialog.value = true
}

async function saveEquipment(): Promise<void> {
  if (equipForm.code.trim() === '' || equipForm.name.trim() === '') {
    ElMessage.warning('请填写编码与名称')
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
  saving.value = true
  try {
    if (equipForm.id == null && equipMode.value === 'template') {
      if (equipForm.templateId == null) {
        ElMessage.warning('请选择设备模板')
        return
      }
      await assetAdminApi.createEquipmentFromTemplate({
        templateId: equipForm.templateId,
        code: equipForm.code.trim(),
        name: equipForm.name.trim(),
        spaceId: equipForm.spaceId,
      })
    } else if (equipForm.id == null) {
      await assetAdminApi.createEquipment({
        code: equipForm.code.trim(),
        name: equipForm.name.trim(),
        equipType: equipForm.equipType.trim(),
        spaceId: equipForm.spaceId,
        vendor: emptyToNull(equipForm.vendor),
        model: emptyToNull(equipForm.model),
        ratedPowerKw: equipForm.ratedPowerKw,
      })
    } else {
      await assetAdminApi.updateEquipment(equipForm.id, {
        code: equipForm.code.trim(),
        name: equipForm.name.trim(),
        equipType: equipForm.equipType.trim(),
        spaceId: equipForm.spaceId,
        vendor: emptyToNull(equipForm.vendor),
        model: emptyToNull(equipForm.model),
        ratedPowerKw: equipForm.ratedPowerKw,
        version: equipForm.version,
      })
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
    await ElMessageBox.confirm(`确认删除设备「${row.name}」？`, '删除确认', { type: 'warning' })
    await assetAdminApi.deleteEquipment(row.id)
    ElMessage.success('已删除')
    await loadEquipments()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(errorText(error))
    }
  }
}

function openPointDialog(): void {
  pointForm.id = null
  pointForm.code = ''
  pointForm.name = ''
  pointForm.sourceType = 'FIELD'
  pointForm.valueType = 'ANALOG'
  pointForm.unit = ''
  pointForm.precision = null
  pointForm.writable = false
  pointForm.enabled = true
  pointForm.expression = ''
  pointForm.version = null
  pointAddressText.value = ''
  pointTagValuesText.value = ''
  pointMarkersText.value = ''
  pointDrawer.value = true
}

function editPoint(row: Point): void {
  pointForm.id = row.id
  pointForm.code = row.code
  pointForm.name = row.name
  pointForm.sourceType = row.sourceType
  pointForm.valueType = row.valueType
  pointForm.unit = row.unit ?? ''
  pointForm.precision = row.precision ?? null
  pointForm.writable = row.writable === true
  pointForm.enabled = row.enabled !== false
  pointForm.expression = row.expression ?? ''
  pointForm.version = row.version ?? null
  pointAddressText.value = row.address == null ? '' : JSON.stringify(row.address)
  pointTagValuesText.value = row.tagValues == null ? '' : JSON.stringify(row.tagValues)
  pointMarkersText.value = (row.markers ?? []).join(',')
  pointDrawer.value = true
}

function parseJson(text: string, label: string): Record<string, unknown> | null {
  if (text.trim() === '') {
    return null
  }
  try {
    return JSON.parse(text) as Record<string, unknown>
  } catch {
    ElMessage.error(`${label} 不是合法 JSON`)
    return null
  }
}

async function savePoint(): Promise<void> {
  if (pointForm.code.trim() === '' || pointForm.name.trim() === '') {
    ElMessage.warning('请填写编码与名称')
    return
  }
  const address = parseJson(pointAddressText.value, '采集地址')
  if (address == null && pointAddressText.value.trim() !== '') {
    return
  }
  const tagValues = parseJson(pointTagValuesText.value, '标签值')
  if (tagValues == null && pointTagValuesText.value.trim() !== '') {
    return
  }
  const markers = pointMarkersText.value
    .split(',')
    .map((item) => item.trim())
    .filter((item) => item !== '')
  saving.value = true
  try {
    const body = {
      code: pointForm.code.trim(),
      name: pointForm.name.trim(),
      sourceType: pointForm.sourceType,
      valueType: pointForm.valueType,
      spaceId: selectedSpaceId.value,
      unit: emptyToNull(pointForm.unit),
      precision: pointForm.precision,
      writable: pointForm.writable,
      enabled: pointForm.enabled,
      expression: emptyToNull(pointForm.expression),
      address,
      tagValues,
      markers,
      version: pointForm.version,
    }
    if (pointForm.id == null) {
      await assetAdminApi.createPoint(body)
    } else {
      await assetAdminApi.updatePoint(pointForm.id, body)
    }
    pointDrawer.value = false
    ElMessage.success('点位已保存')
    await loadPoints()
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    saving.value = false
  }
}

async function removePoint(row: Point): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除点位「${row.name}」？`, '删除确认', { type: 'warning' })
    await assetAdminApi.deletePoint(row.id)
    ElMessage.success('已删除')
    await loadPoints()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(errorText(error))
    }
  }
}

async function onImportChange(file: UploadFile): Promise<void> {
  if (file.raw == null) {
    return
  }
  try {
    importReport.value = await assetAdminApi.validateImport(file.raw)
    importDialog.value = true
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

async function confirmImport(): Promise<void> {
  if (importReport.value == null) {
    return
  }
  try {
    const result = await assetAdminApi.commitImport(importReport.value.importToken)
    importDialog.value = false
    ElMessage.success(`导入任务已提交（${result.taskId}），稍后刷新查看`)
    await loadPoints()
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

async function exportPoints(): Promise<void> {
  try {
    const params = new URLSearchParams()
    if (selectedSpaceId.value != null) {
      params.set('spaceId', selectedSpaceId.value)
    }
    const headers: Record<string, string> = {}
    const token = getAccessToken()
    if (token != null) {
      headers.Authorization = `Bearer ${token}`
    }
    const projectId = getProjectId()
    if (projectId != null) {
      headers['X-Project-Id'] = projectId
    }
    const response = await fetch(`/api/v1/points:export?${params.toString()}`, {
      headers,
      credentials: 'include',
    })
    if (!response.ok) {
      throw new Error(`导出失败（HTTP ${response.status}）`)
    }
    const blob = await response.blob()
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = 'points.xlsx'
    link.click()
    URL.revokeObjectURL(url)
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

function emptyToNull(value: string): string | null {
  return value.trim() === '' ? null : value.trim()
}

onMounted(async () => {
  await loadTree()
  await Promise.all([loadEquipments(), loadPoints(), loadTemplates()])
})
</script>

<style scoped>
.layout {
  display: grid;
  grid-template-columns: 280px minmax(0, 1fr);
  gap: 16px;
  align-items: start;
}

.space-panel {
  min-height: 560px;
}

.tree-body {
  max-height: 640px;
  overflow: auto;
}

.tree-node {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
  padding-right: 4px;
}

.tree-label {
  overflow: hidden;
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

.main-panel {
  min-height: 560px;
}

.asset-tabs {
  padding: 4px 16px 16px;
}

.tab-toolbar {
  margin-bottom: 12px;
}

.hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.spacer {
  flex: 1;
}

.import-summary {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--bms-text-secondary);
}
</style>
