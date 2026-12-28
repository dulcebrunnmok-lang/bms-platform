<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">用户管理</h2>
        <p class="page-subtitle">
          账号目录全局共享、角色归属当前项目；停用账号与重置密码都会立即注销该账号的在线会话
        </p>
      </div>
      <div class="toolbar">
        <el-button :loading="loading" @click="reload">刷新</el-button>
        <el-button v-if="canWrite" type="primary" @click="openDialog()">新增用户</el-button>
      </div>
    </header>

    <ul class="stat-grid">
      <li class="stat-card">
        <div class="stat-label">账号总数</div>
        <div class="stat-value">{{ stats.total }}<span class="stat-unit">个</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">启用中</div>
        <div class="stat-value">{{ stats.enabled }}<span class="stat-unit">个</span></div>
      </li>
      <li class="stat-card">
        <div class="stat-label">已停用</div>
        <div class="stat-value">{{ stats.disabled }}<span class="stat-unit">个</span></div>
        <p class="stat-note">停用后无法登录，在线会话立即失效</p>
      </li>
      <li class="stat-card">
        <div class="stat-label">可分配角色</div>
        <div class="stat-value">{{ roles.length }}<span class="stat-unit">个</span></div>
        <p class="stat-note">角色与权限码在「角色权限」页维护</p>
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
          placeholder="按用户名或姓名搜索"
          clearable
          style="width: 220px"
          @keyup.enter="loadUsers"
          @clear="loadUsers"
        />
        <el-select
          v-model="statusFilter"
          placeholder="全部状态"
          clearable
          style="width: 120px"
          @change="applyFilter"
        >
          <el-option label="启用" value="true" />
          <el-option label="停用" value="false" />
        </el-select>
        <el-select
          v-model="roleFilter"
          placeholder="全部角色"
          clearable
          filterable
          style="width: 180px"
          @change="applyFilter"
        >
          <el-option v-for="role in roles" :key="role.id" :label="role.name" :value="role.id" />
          <el-option label="未分配角色" value="__NONE__" />
        </el-select>
        <el-button :loading="loading" @click="loadUsers">查询</el-button>
        <el-button v-if="hasFilter" link type="primary" @click="resetFilters">清空筛选</el-button>
        <span class="spacer" />
        <span class="hint">
          共 {{ filteredUsers.length }} 个账号<template v-if="truncated">
            （服务端 {{ serverTotal }} 个，仅展示前 200 个，请用关键字缩小范围）</template
          >
        </span>
      </div>
    </section>

    <section class="panel">
      <el-table
        v-loading="loading"
        :data="pagedUsers"
        size="small"
        border
        empty-text="没有符合条件的账号"
      >
        <el-table-column label="用户名" min-width="170" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="username">{{ row.username }}</span>
            <el-tag v-if="row.id === auth.user?.id" size="small" effect="plain" class="self-tag">
              我
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="姓名" width="120" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.displayName">{{ row.displayName }}</span>
            <span v-else class="empty-inline">未填写</span>
          </template>
        </el-table-column>
        <el-table-column label="角色" min-width="200">
          <template #default="{ row }">
            <span v-if="roleNames(row.roleIds).length === 0" class="empty-inline">未分配</span>
            <span v-else class="tag-list">
              <el-tag v-for="role in roleNames(row.roleIds)" :key="role" size="small" effect="plain">
                {{ role }}
              </el-tag>
            </span>
          </template>
        </el-table-column>
        <el-table-column label="联系方式" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <div class="contact">{{ row.email ?? '—' }}</div>
            <div class="contact contact-sub">{{ row.phone ?? '—' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="最近登录" width="170">
          <template #default="{ row }">
            <span v-if="row.lastLoginAt" class="mono">{{ formatTime(row.lastLoginAt) }}</span>
            <span v-else class="empty-inline">从未登录</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tooltip
              v-if="row.id === auth.user?.id"
              content="不能停用当前登录的账号"
              placement="top"
            >
              <el-switch :model-value="row.enabled" size="small" disabled />
            </el-tooltip>
            <el-switch
              v-else-if="canWrite"
              :model-value="row.enabled"
              size="small"
              :loading="togglingId === row.id"
              @change="toggleUser(row, $event)"
            />
            <el-tag v-else size="small" :type="row.enabled ? 'success' : 'info'">
              {{ row.enabled ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="canWrite" label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openDialog(row)">编辑</el-button>
            <el-button link type="primary" @click="openPasswordDialog(row)">重置密码</el-button>
            <el-button
              link
              type="danger"
              :disabled="row.id === auth.user?.id"
              @click="remove(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="table-foot">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50, 100]"
          :total="filteredUsers.length"
          layout="total, sizes, prev, pager, next"
          background
          @size-change="page = 1"
        />
      </div>
    </section>

    <el-dialog v-model="dialog" :title="form.id == null ? '新增用户' : '编辑用户'" width="520px">
      <el-form :model="form" label-width="100px">
        <el-form-item label="用户名" required>
          <el-input v-model="form.username" :disabled="form.id != null" placeholder="登录账号" />
          <p class="form-hint">账号创建后不可改名，如需更换请新建账号并转移角色。</p>
        </el-form-item>
        <el-form-item label="姓名"><el-input v-model="form.displayName" maxlength="64" /></el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="form.email" maxlength="128" placeholder="用于接收告警通知" />
        </el-form-item>
        <el-form-item label="手机号">
          <el-input v-model="form.phone" maxlength="32" placeholder="用于短信通知" />
        </el-form-item>
        <el-form-item v-if="form.id == null" label="初始密码" required>
          <el-input
            v-model="form.password"
            type="password"
            show-password
            placeholder="至少 10 位"
          />
          <p class="form-hint">至少 10 位，且包含大写、小写、数字、符号中的至少 3 类。</p>
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.roleIds" multiple filterable style="width: 100%">
            <el-option v-for="role in roles" :key="role.id" :label="role.name" :value="role.id" />
          </el-select>
          <p v-if="form.roleIds.length === 0" class="form-hint">
            未分配角色的账号可以登录，但没有任何功能权限。
          </p>
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="form.enabled" :disabled="isSelf" />
          <p v-if="isSelf" class="form-hint">不能停用当前登录的账号。</p>
        </el-form-item>

        <el-alert
          v-if="formError != null"
          :title="formError"
          type="error"
          :closable="false"
          show-icon
          style="margin-bottom: 12px"
        />
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="passwordDialog" title="重置密码" width="440px">
      <el-alert
        title="重置后该账号的全部在线会话立即失效，用户需用新密码重新登录。"
        type="warning"
        :closable="false"
        show-icon
        style="margin-bottom: 16px"
      />
      <el-form :model="passwordForm" label-width="92px">
        <el-form-item label="账号">
          <span class="mono">{{ passwordTarget?.username ?? '—' }}</span>
        </el-form-item>
        <el-form-item label="新密码" required>
          <el-input
            v-model="passwordForm.password"
            type="password"
            show-password
            placeholder="至少 10 位"
          />
        </el-form-item>
        <el-form-item label="确认密码" required>
          <el-input v-model="passwordForm.confirm" type="password" show-password />
        </el-form-item>
        <p class="form-hint form-hint-block">
          至少 10 位，且包含大写、小写、数字、符号中的至少 3 类。
        </p>
        <el-alert
          v-if="passwordError != null"
          :title="passwordError"
          type="error"
          :closable="false"
          show-icon
        />
      </el-form>
      <template #footer>
        <el-button @click="passwordDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="savePassword">重置密码</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { ElMessage, ElMessageBox } from 'element-plus'
import { computed, onMounted, reactive, ref, watch } from 'vue'

import { iamApi, type Role, type User, type UserUpsert } from '@/api/iam'
import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()

const canWrite = computed(() => auth.hasPermission('iam:user:write'))

const users = ref<User[]>([])
const roles = ref<Role[]>([])
const serverTotal = ref(0)
const loading = ref(false)
const saving = ref(false)
const togglingId = ref<string | null>(null)
const errorMessage = ref<string | null>(null)
const formError = ref<string | null>(null)

const keyword = ref('')
const statusFilter = ref<'' | 'true' | 'false'>('')
const roleFilter = ref('')
const page = ref(1)
const size = ref(20)

const dialog = ref(false)
const passwordDialog = ref(false)
const passwordTarget = ref<User | null>(null)
const passwordError = ref<string | null>(null)
const passwordForm = reactive({ password: '', confirm: '' })

const stats = reactive({ total: 0, enabled: 0, disabled: 0 })

const form = reactive<{
  id: string | null
  username: string
  displayName: string
  email: string
  phone: string
  password: string
  enabled: boolean
  roleIds: string[]
  version: number | null
}>(emptyForm())

const isSelf = computed(() => form.id != null && form.id === auth.user?.id)

const hasFilter = computed(
  () =>
    keyword.value.trim() !== '' || statusFilter.value !== '' || roleFilter.value !== '',
)

const truncated = computed(() => serverTotal.value > users.value.length)

const filteredUsers = computed(() =>
  users.value.filter((user) => {
    if (roleFilter.value === '__NONE__') {
      return (user.roleIds ?? []).length === 0
    }
    if (roleFilter.value !== '') {
      return (user.roleIds ?? []).includes(roleFilter.value)
    }
    return true
  }),
)

const pagedUsers = computed(() => {
  const start = (page.value - 1) * size.value
  return filteredUsers.value.slice(start, start + size.value)
})

watch(filteredUsers, () => {
  const maxPage = Math.max(Math.ceil(filteredUsers.value.length / size.value), 1)
  if (page.value > maxPage) {
    page.value = maxPage
  }
})

onMounted(() => {
  void reload()
})

async function reload(): Promise<void> {
  await Promise.all([loadUsers(), loadRoles(), loadStats()])
}

async function loadUsers(): Promise<void> {
  loading.value = true
  errorMessage.value = null
  try {
    const result = await iamApi.listUsers({
      keyword: keyword.value.trim() === '' ? undefined : keyword.value.trim(),
      enabled: statusFilter.value === '' ? undefined : statusFilter.value === 'true',
      page: 1,
      size: 200,
    })
    users.value = result.items
    serverTotal.value = result.total
    page.value = 1
  } catch (error) {
    users.value = []
    serverTotal.value = 0
    errorMessage.value = toMessage(error)
  } finally {
    loading.value = false
  }
}

async function loadRoles(): Promise<void> {
  try {
    roles.value = (await iamApi.listRoles({ size: 200 })).items
  } catch {
    roles.value = []
  }
}

/** 统计不受筛选影响，单独取总数与启用数，避免用当前页数据推断。 */
async function loadStats(): Promise<void> {
  try {
    const [all, enabled] = await Promise.all([
      iamApi.listUsers({ page: 1, size: 1 }),
      iamApi.listUsers({ page: 1, size: 1, enabled: true }),
    ])
    stats.total = all.total
    stats.enabled = enabled.total
    stats.disabled = Math.max(all.total - enabled.total, 0)
  } catch {
    // 统计失败不影响列表使用
  }
}

function applyFilter(): void {
  page.value = 1
  void loadUsers()
}

function resetFilters(): void {
  keyword.value = ''
  statusFilter.value = ''
  roleFilter.value = ''
  page.value = 1
  void loadUsers()
}

function emptyForm(): {
  id: string | null
  username: string
  displayName: string
  email: string
  phone: string
  password: string
  enabled: boolean
  roleIds: string[]
  version: number | null
} {
  return {
    id: null,
    username: '',
    displayName: '',
    email: '',
    phone: '',
    password: '',
    enabled: true,
    roleIds: [],
    version: null,
  }
}

function resetForm(): void {
  Object.assign(form, emptyForm())
  formError.value = null
}

function openDialog(user?: User): void {
  resetForm()
  if (user != null) {
    form.id = user.id
    form.username = user.username
    form.displayName = user.displayName ?? ''
    form.email = user.email ?? ''
    form.phone = user.phone ?? ''
    form.enabled = user.enabled
    form.roleIds = [...(user.roleIds ?? [])]
    form.version = user.version ?? null
  }
  dialog.value = true
}

function openPasswordDialog(user: User): void {
  passwordTarget.value = user
  passwordForm.password = ''
  passwordForm.confirm = ''
  passwordError.value = null
  passwordDialog.value = true
}

/** 以账号现有信息补齐更新请求体，避免启停、改密时丢失角色或资料。 */
function userUpsert(user: User, patch: Partial<UserUpsert>): UserUpsert {
  const payload: UserUpsert = {
    username: user.username,
    displayName: user.displayName ?? null,
    email: user.email ?? null,
    phone: user.phone ?? null,
    enabled: user.enabled,
    roleIds: [...(user.roleIds ?? [])],
    version: user.version ?? null,
  }
  return { ...payload, ...patch }
}

async function toggleUser(user: User, value: string | number | boolean): Promise<void> {
  if (!canWrite.value || user.id === auth.user?.id) {
    return
  }
  const enabled = Boolean(value)
  if (!enabled) {
    try {
      await ElMessageBox.confirm(
        `停用后「${user.username}」将立即退出登录且无法再次登录，确认停用？`,
        '停用账号',
        { type: 'warning', confirmButtonText: '停用', cancelButtonText: '取消' },
      )
    } catch {
      return
    }
  }
  togglingId.value = user.id
  try {
    const updated = await iamApi.updateUser(user.id, userUpsert(user, { enabled }))
    user.enabled = updated.enabled ?? enabled
    user.version = updated.version ?? user.version
    ElMessage.success(`账号「${user.username}」已${enabled ? '启用' : '停用'}`)
    await loadStats()
  } catch (error) {
    ElMessage.error(toMessage(error))
    await loadUsers()
  } finally {
    togglingId.value = null
  }
}

function validatePassword(password: string): string | null {
  if (password.length < 10) {
    return '密码至少 10 位'
  }
  const classes =
    (/[a-z]/.test(password) ? 1 : 0) +
    (/[A-Z]/.test(password) ? 1 : 0) +
    (/\d/.test(password) ? 1 : 0) +
    (/[^A-Za-z0-9]/.test(password) ? 1 : 0)
  if (classes < 3) {
    return '密码需包含大写字母、小写字母、数字、符号中的至少 3 类'
  }
  return null
}

async function save(): Promise<void> {
  formError.value = null
  const username = form.username.trim()
  if (username === '') {
    formError.value = '请填写用户名'
    return
  }
  if (username.length > 64) {
    formError.value = '用户名不能超过 64 个字符'
    return
  }
  const email = form.email.trim()
  if (email !== '' && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email)) {
    formError.value = '邮箱格式不正确'
    return
  }
  const phone = form.phone.trim()
  if (phone !== '' && !/^[\d+\-\s]{5,32}$/.test(phone)) {
    formError.value = '手机号格式不正确'
    return
  }
  if (form.id == null) {
    const violation = validatePassword(form.password)
    if (violation != null) {
      formError.value = violation
      return
    }
  }
  if (isSelf.value && !form.enabled) {
    formError.value = '不能停用当前登录的账号'
    return
  }
  saving.value = true
  try {
    const body: UserUpsert = {
      username,
      displayName: form.displayName.trim() === '' ? null : form.displayName.trim(),
      email: email === '' ? null : email,
      phone: phone === '' ? null : phone,
      enabled: form.enabled,
      roleIds: form.roleIds,
      version: form.version,
    }
    if (form.id == null) {
      body.password = form.password
      await iamApi.createUser(body)
      ElMessage.success('用户已创建')
    } else {
      await iamApi.updateUser(form.id, body)
      ElMessage.success('用户已保存')
    }
    dialog.value = false
    await Promise.all([loadUsers(), loadStats()])
  } catch (error) {
    formError.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function savePassword(): Promise<void> {
  const target = passwordTarget.value
  if (target == null) {
    return
  }
  passwordError.value = null
  const violation = validatePassword(passwordForm.password)
  if (violation != null) {
    passwordError.value = violation
    return
  }
  if (passwordForm.password !== passwordForm.confirm) {
    passwordError.value = '两次输入的密码不一致'
    return
  }
  saving.value = true
  try {
    await iamApi.updateUser(target.id, userUpsert(target, { password: passwordForm.password }))
    ElMessage.success(`账号「${target.username}」密码已重置，旧会话已失效`)
    passwordDialog.value = false
  } catch (error) {
    passwordError.value = toMessage(error)
  } finally {
    saving.value = false
  }
}

async function remove(user: User): Promise<void> {
  if (user.id === auth.user?.id) {
    ElMessage.warning('不能删除当前登录的账号')
    return
  }
  try {
    await ElMessageBox.confirm(
      `确认删除账号「${user.username}」？该账号的在线会话将立即失效，历史审计记录会保留。`,
      '删除账号',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await iamApi.deleteUser(user.id)
    ElMessage.success('账号已删除')
    await Promise.all([loadUsers(), loadStats()])
  } catch (error) {
    errorMessage.value = toMessage(error)
  }
}

function roleNames(ids?: string[]): string[] {
  if (ids == null || ids.length === 0) {
    return []
  }
  return ids.map((id) => roles.value.find((role) => role.id === id)?.name ?? id)
}

function formatTime(value: string): string {
  const date = new Date(value)
  return Number.isNaN(date.getTime())
    ? value
    : date.toLocaleString('zh-CN', { hour12: false })
}

function toMessage(error: unknown): string {
  return error instanceof ApiError ? error.message : '操作失败，请稍后重试'
}
</script>

<style scoped>
.username {
  font-weight: 500;
}

.self-tag {
  margin-left: 6px;
}

.tag-list {
  display: inline-flex;
  flex-wrap: wrap;
  gap: 4px;
}

.contact {
  line-height: 1.5;
}

.contact-sub {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.table-foot {
  display: flex;
  justify-content: flex-end;
  padding-top: 12px;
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
