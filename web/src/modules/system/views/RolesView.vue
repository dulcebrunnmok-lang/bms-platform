<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">角色权限</h2>
        <p class="page-subtitle">
          角色是项目级实体，用户通过角色获得权限码；权限码保存后对该角色下的全部账号立即生效
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="reload">刷新</el-button>
        <el-button v-if="canWrite" type="primary" @click="openDialog()">新增角色</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">角色总数</div>
        <div class="stat-value">{{ roles.length }}<span class="stat-unit">个</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">已授权权限码</div>
        <div class="stat-value">{{ usedPermissionCount }}<span class="stat-unit">个</span></div>
        <p class="stat-note">全部角色涉及的权限码去重数</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">覆盖模块</div>
        <div class="stat-value">{{ usedModuleCount }}<span class="stat-unit">个</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">未配置权限</div>
        <div class="stat-value">{{ emptyPermissionCount }}<span class="stat-unit">个</span></div>
        <p class="stat-note">无权限码的角色登录后看不到任何功能</p>
      </li>
    </ul>

    <el-alert
      v-if="errorMessage != null"
      :title="errorMessage"
      type="error"
      :closable="false"
      show-icon
    />

    <section class="panel">
      <div class="panel-body filter-bar">
        <el-input
          v-model="keyword"
          placeholder="按编码、名称或说明搜索"
          clearable
          style="width: 240px"
        />
        <el-select v-model="permissionFilter" placeholder="权限配置" clearable style="width: 140px">
          <el-option label="已配置权限" value="HAS" />
          <el-option label="未配置权限" value="NONE" />
        </el-select>
        <el-button v-if="hasFilter" link type="primary" @click="resetFilters">清空筛选</el-button>
        <span class="spacer" />
        <span class="hint">
          共 {{ filteredRoles.length }} 个角色<template v-if="truncated">
            （服务端 {{ serverTotal }} 个，仅展示前 200 个）</template
          >
        </span>
      </div>
    </section>

    <section class="panel">
      <el-table
        v-loading="loading"
        :data="filteredRoles"
        size="small"
        border
        empty-text="没有符合条件的角色"
      >
        <el-table-column label="编码" width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="mono">{{ row.code }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="name" label="名称" width="150" show-overflow-tooltip />
        <el-table-column label="说明" min-width="180" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.description">{{ row.description }}</span>
            <span v-else class="empty-inline">—</span>
          </template>
        </el-table-column>
        <el-table-column label="权限码" min-width="220">
          <template #default="{ row }">
            <el-tooltip
              v-if="(row.permissionCodes ?? []).length > 0"
              :content="(row.permissionCodes ?? []).join('、')"
              placement="top"
            >
              <span class="tag-list">
                <el-tag
                  v-for="code in (row.permissionCodes ?? []).slice(0, 2)"
                  :key="code"
                  size="small"
                  effect="plain"
                >
                  {{ code }}
                </el-tag>
                <el-tag
                  v-if="(row.permissionCodes ?? []).length > 2"
                  size="small"
                  type="info"
                  effect="plain"
                >
                  +{{ (row.permissionCodes ?? []).length - 2 }}
                </el-tag>
              </span>
            </el-tooltip>
            <el-tag v-else size="small" type="warning" effect="plain">未配置</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="成员" width="80" align="right">
          <template #default="{ row }">{{ memberCount(row.id) }}</template>
        </el-table-column>
        <el-table-column label="数据范围" width="100" align="right">
          <template #default="{ row }">
            {{ (row.dataScopes ?? []).length === 0 ? '全部' : `${(row.dataScopes ?? []).length} 项` }}
          </template>
        </el-table-column>
        <el-table-column v-if="canWrite" label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openPermissionDialog(row)">配置权限</el-button>
            <el-button link type="primary" @click="openDialog(row)">编辑</el-button>
            <el-button link type="primary" @click="duplicateRole(row)">复制</el-button>
            <el-button link type="danger" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
      <p v-if="truncated" class="panel-foot">
        角色成员数按已加载的前 200 个账号统计，账号更多时请用关键字核对。
      </p>
    </section>

    <el-dialog v-model="dialog" :title="form.id == null ? '新增角色' : '编辑角色'" width="480px">
      <el-form :model="form" label-width="92px">
        <el-form-item label="编码" required>
          <el-input
            v-model="form.code"
            :disabled="form.id != null"
            placeholder="小写字母、数字与连字符，如 operator"
          />
          <p class="form-hint">2~32 位小写字母、数字或连字符，创建后不可修改。</p>
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="form.name" maxlength="64" />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="256" />
        </el-form-item>
        <el-alert
          v-if="formError != null"
          :title="formError"
          type="error"
          :closable="false"
          show-icon
        />
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="permissionDialog" title="配置权限码" width="680px">
      <div class="perm-head">
        <el-input
          v-model="permissionKeyword"
          placeholder="搜索权限码或模块"
          clearable
          style="width: 240px"
        />
        <span class="spacer" />
        <span class="hint">已选 {{ permissionCodes.length }} / {{ allPermissionCodes.length }} 个</span>
      </div>
      <div class="perm-groups">
        <div v-for="group in visiblePermissionGroups" :key="group.key" class="perm-group">
          <header class="perm-group-head">
            <strong>{{ group.label }}</strong>
            <span class="hint">{{ selectedInGroup(group.codes) }}/{{ group.codes.length }}</span>
            <span class="spacer" />
            <el-button link type="primary" @click="toggleGroup(group.codes)">
              {{ allSelected(group.codes) ? '清空本组' : '全选本组' }}
            </el-button>
          </header>
          <el-checkbox-group v-model="permissionCodes">
            <el-checkbox v-for="code in group.codes" :key="code" :value="code" class="perm-item">
              <span class="mono">{{ code }}</span>
            </el-checkbox>
          </el-checkbox-group>
        </div>
        <p v-if="visiblePermissionGroups.length === 0" class="empty">没有匹配的权限码</p>
      </div>
      <el-alert
        v-if="permissionError != null"
        :title="permissionError"
        type="error"
        :closable="false"
        show-icon
        style="margin-top: 12px"
      />
      <template #footer>
        <el-button @click="permissionDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="savePermissions">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, reactive, ref } from 'vue'

import { iamApi, type Role, type User } from '@/api/iam'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const MODULE_LABELS: Record<string, string> = {
  ai: 'AI 分析',
  alm: '告警',
  ast: '资产',
  ctl: '控制',
  gfx: '组态',
  iam: '身份与权限',
  nrg: '能耗',
  ops: '运维',
  rpt: '报表',
  rt: '实时数据',
  strategy: '策略联动',
}

const auth = useAuthStore()

const canWrite = computed(() => auth.hasPermission('iam:role:write'))

const roles = ref<Role[]>([])
const users = ref<User[]>([])
const serverTotal = ref(0)
const loading = ref(false)
const saving = ref(false)
const errorMessage = ref<string | null>(null)
const formError = ref<string | null>(null)
const permissionError = ref<string | null>(null)

const keyword = ref('')
const permissionFilter = ref<'' | 'HAS' | 'NONE'>('')
const dialog = ref(false)
const permissionDialog = ref(false)
const permissionRoleId = ref<string | null>(null)
const permissionCodes = ref<string[]>([])
const permissionKeyword = ref('')

const form = reactive<{
  id: string | null
  code: string
  name: string
  description: string
  version: number | null
}>({ id: null, code: '', name: '', description: '', version: null })

const hasFilter = computed(() => keyword.value.trim() !== '' || permissionFilter.value !== '')

const truncated = computed(() => serverTotal.value > roles.value.length)

const filteredRoles = computed(() =>
  roles.value.filter((role) => {
    const trimmed = keyword.value.trim().toLowerCase()
    if (trimmed !== '') {
      const haystack = [role.code, role.name, role.description ?? ''].join(' ').toLowerCase()
      if (!haystack.includes(trimmed)) {
        return false
      }
    }
    const count = (role.permissionCodes ?? []).length
    if (permissionFilter.value === 'HAS' && count === 0) {
      return false
    }
    if (permissionFilter.value === 'NONE' && count > 0) {
      return false
    }
    return true
  }),
)

const usedPermissionCount = computed(() => {
  const codes = new Set<string>()
  for (const role of roles.value) {
    for (const code of role.permissionCodes ?? []) {
      codes.add(code)
    }
  }
  return codes.size
})

const usedModuleCount = computed(() => {
  const modules = new Set<string>()
  for (const role of roles.value) {
    for (const code of role.permissionCodes ?? []) {
      modules.add(code.split(':')[0] ?? code)
    }
  }
  return modules.size
})

const emptyPermissionCount = computed(
  () => roles.value.filter((role) => (role.permissionCodes ?? []).length === 0).length,
)

/** 权限字典：当前账号权限与各角色已授权码的并集。 */
const allPermissionCodes = computed(() => {
  const codes = new Set<string>(auth.permissions)
  for (const role of roles.value) {
    for (const code of role.permissionCodes ?? []) {
      codes.add(code)
    }
  }
  return [...codes].sort()
})

const permissionGroups = computed(() => {
  const groups = new Map<string, string[]>()
  for (const code of allPermissionCodes.value) {
    const prefix = code.split(':')[0] ?? 'other'
    const list = groups.get(prefix) ?? []
    list.push(code)
    groups.set(prefix, list)
  }
  return [...groups.entries()]
    .sort((a, b) => a[0].localeCompare(b[0]))
    .map(([key, codes]) => ({
      key,
      label: MODULE_LABELS[key] ?? key,
      codes: codes.sort(),
    }))
})

const visiblePermissionGroups = computed(() => {
  const trimmed = permissionKeyword.value.trim().toLowerCase()
  if (trimmed === '') {
    return permissionGroups.value
  }
  return permissionGroups.value
    .map((group) => ({
      ...group,
      codes: group.codes.filter(
        (code) => code.toLowerCase().includes(trimmed) || group.label.includes(trimmed),
      ),
    }))
    .filter((group) => group.codes.length > 0)
})

onMounted(() => {
  void reload()
})

async function reload(): Promise<void> {
  await Promise.all([loadRoles(), loadUsers()])
}

async function loadRoles(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    const result = await iamApi.listRoles({ page: 1, size: 200 })
    roles.value = result.items
    serverTotal.value = result.total
  } catch (error) {
    roles.value = []
    serverTotal.value = 0
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

async function loadUsers(): Promise<void> {
  try {
    users.value = (await iamApi.listUsers({ page: 1, size: 200 })).items
  } catch {
    users.value = []
  }
}

function memberCount(roleId: string): number {
  return users.value.filter((user) => (user.roleIds ?? []).includes(roleId)).length
}

function resetFilters(): void {
  keyword.value = ''
  permissionFilter.value = ''
}

function openDialog(role?: Role): void {
  formError.value = null
  form.id = role?.id ?? null
  form.code = role?.code ?? ''
  form.name = role?.name ?? ''
  form.description = role?.description ?? ''
  form.version = role?.version ?? null
  dialog.value = true
}

async function save(): Promise<void> {
  formError.value = null
  const code = form.code.trim()
  const name = form.name.trim()
  if (!/^[a-z0-9-]{2,32}$/.test(code)) {
    formError.value = '角色编码需为 2~32 位小写字母、数字或连字符'
    return
  }
  if (name === '') {
    formError.value = '请填写角色名称'
    return
  }
  saving.value = true
  try {
    const body = {
      code,
      name,
      description: form.description.trim() === '' ? null : form.description.trim(),
      version: form.version,
    }
    if (form.id == null) {
      const created = await iamApi.createRole(body)
      dialog.value = false
      ElMessage.success('角色已创建，请继续配置权限码')
      await loadRoles()
      openPermissionDialog(created)
    } else {
      await iamApi.updateRole(form.id, body)
      dialog.value = false
      ElMessage.success('角色已保存')
      await loadRoles()
    }
  } catch (error) {
    formError.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

function openPermissionDialog(role: Role): void {
  permissionRoleId.value = role.id
  permissionCodes.value = [...(role.permissionCodes ?? [])]
  permissionKeyword.value = ''
  permissionError.value = null
  permissionDialog.value = true
}

function selectedInGroup(codes: string[]): number {
  return codes.filter((code) => permissionCodes.value.includes(code)).length
}

function allSelected(codes: string[]): boolean {
  return codes.length > 0 && codes.every((code) => permissionCodes.value.includes(code))
}

function toggleGroup(codes: string[]): void {
  if (allSelected(codes)) {
    permissionCodes.value = permissionCodes.value.filter((code) => !codes.includes(code))
    return
  }
  permissionCodes.value = [...new Set([...permissionCodes.value, ...codes])]
}

async function savePermissions(): Promise<void> {
  if (permissionRoleId.value == null) {
    return
  }
  permissionError.value = null
  saving.value = true
  try {
    await iamApi.setRolePermissions(permissionRoleId.value, permissionCodes.value)
    ElMessage.success(`权限已保存，共 ${permissionCodes.value.length} 个权限码`)
    permissionDialog.value = false
    await loadRoles()
  } catch (error) {
    permissionError.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function duplicateRole(role: Role): Promise<void> {
  const codes = role.permissionCodes ?? []
  try {
    await ElMessageBox.confirm(
      `将复制角色「${role.name}」并同步 ${codes.length} 个权限码创建新角色，确认继续？`,
      '复制角色',
      { type: 'info', confirmButtonText: '复制', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  saving.value = true
  try {
    const suffix = '-copy'
    const created = await iamApi.createRole({
      code: `${role.code.slice(0, 32 - suffix.length)}${suffix}`,
      name: `${role.name}（副本）`.slice(0, 64),
      description: role.description ?? null,
      version: null,
    })
    if (codes.length > 0) {
      try {
        await iamApi.setRolePermissions(created.id, [...codes])
      } catch (error) {
        ElMessage.warning(`角色已创建，但权限码复制失败：${toMessage(error)}`)
      }
    }
    ElMessage.success('角色已复制，请按需调整名称与权限')
    await loadRoles()
  } catch (error) {
    errorMessage.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function remove(role: Role): Promise<void> {
  const members = memberCount(role.id)
  if (members > 0) {
    ElMessage.warning(`角色「${role.name}」仍有 ${members} 个账号使用，请先在用户管理中调整角色`)
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认删除角色「${role.name}」？删除后其 ${(role.permissionCodes ?? []).length} 个权限码一并移除，且不可恢复。`,
      '删除角色',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await iamApi.deleteRole(role.id)
    ElMessage.success('角色已删除')
    await loadRoles()
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.tag-list {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
}

.panel-foot {
  margin: 0;
  padding: 10px 16px 0;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.form-hint {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--bms-text-secondary);
  line-height: 1.6;
}

.perm-head {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.perm-groups {
  max-height: 420px;
  overflow-y: auto;
  padding-right: 4px;
}

.perm-group {
  padding: 10px 12px;
  border: 1px solid var(--bms-border);
  border-radius: var(--bms-radius-sm);
  background: var(--bms-bg-muted);
}

.perm-group + .perm-group {
  margin-top: 10px;
}

.perm-group-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 6px;
  font-size: 13px;
}

.perm-item {
  min-width: 200px;
  margin-right: 12px;
}
</style>
