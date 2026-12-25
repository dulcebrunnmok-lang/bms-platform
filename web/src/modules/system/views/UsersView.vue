<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">用户管理</h2>
        <p class="page-subtitle">维护平台账号、启用状态与角色分配</p>
      </div>
      <div class="toolbar">
        <el-button @click="load">刷新</el-button>
        <el-button type="primary" @click="openDialog()">新增用户</el-button>
      </div>
    </header>

    <section class="panel">
      <div class="panel-head">
        <div class="toolbar">
          <el-input
            v-model="keyword"
            placeholder="按用户名或姓名搜索"
            clearable
            style="width: 240px"
            @keyup.enter="load"
          />
          <el-select v-model="enabledFilter" placeholder="全部状态" clearable style="width: 130px" @change="load">
            <el-option label="启用" :value="true" />
            <el-option label="停用" :value="false" />
          </el-select>
          <el-button @click="load">查询</el-button>
        </div>
        <span class="hint">共 {{ total }} 个账号</span>
      </div>
      <div class="panel-body">
        <el-table v-loading="loading" :data="users" size="small" border empty-text="暂无用户">
          <el-table-column prop="username" label="用户名" width="150" />
          <el-table-column prop="displayName" label="姓名" width="140" />
          <el-table-column prop="email" label="邮箱" min-width="180" />
          <el-table-column prop="phone" label="手机号" width="140" />
          <el-table-column label="角色" min-width="180">
            <template #default="{ row }">
              <el-tag v-for="role in roleNames(row.roleIds)" :key="role" size="small" class="tag">
                {{ role }}
              </el-tag>
              <span v-if="roleNames(row.roleIds).length === 0" class="empty-inline">—</span>
            </template>
          </el-table-column>
          <el-table-column label="状态" width="90">
            <template #default="{ row }">
              <el-tag :type="row.enabled ? 'success' : 'info'" size="small">
                {{ row.enabled ? '启用' : '停用' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column prop="lastLoginAt" label="最近登录" width="180" />
          <el-table-column label="操作" width="130" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openDialog(row)">编辑</el-button>
              <el-button link type="danger" @click="remove(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <div class="pager">
          <el-pagination
            v-model:current-page="page"
            :page-size="size"
            :total="total"
            layout="prev, pager, next"
            @current-change="load"
          />
        </div>
      </div>
    </section>

    <el-dialog v-model="dialog" :title="form.id == null ? '新增用户' : '编辑用户'" width="520px">
      <el-form :model="form" label-width="96px">
        <el-form-item label="用户名" required>
          <el-input v-model="form.username" :disabled="form.id != null" placeholder="登录账号" />
        </el-form-item>
        <el-form-item label="姓名"><el-input v-model="form.displayName" /></el-form-item>
        <el-form-item label="邮箱"><el-input v-model="form.email" /></el-form-item>
        <el-form-item label="手机号"><el-input v-model="form.phone" /></el-form-item>
        <el-form-item :label="form.id == null ? '初始密码' : '重置密码'">
          <el-input
            v-model="form.password"
            type="password"
            show-password
            :placeholder="form.id == null ? '至少 8 位' : '留空表示不修改'"
          />
        </el-form-item>
        <el-form-item label="角色">
          <el-select v-model="form.roleIds" multiple style="width: 100%">
            <el-option v-for="role in roles" :key="role.id" :label="role.name" :value="role.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="启用"><el-switch v-model="form.enabled" /></el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { iamApi, type Role, type User } from '@/api/iam'

const users = ref<User[]>([])
const roles = ref<Role[]>([])
const total = ref(0)
const page = ref(1)
const size = 20
const keyword = ref('')
const enabledFilter = ref<boolean | null>(null)
const loading = ref(false)
const saving = ref(false)
const dialog = ref(false)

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
}>({
  id: null,
  username: '',
  displayName: '',
  email: '',
  phone: '',
  password: '',
  enabled: true,
  roleIds: [],
  version: null,
})

function errorText(error: unknown): string {
  return error instanceof Error ? error.message : '操作失败'
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const result = await iamApi.listUsers({
      keyword: keyword.value.trim() === '' ? undefined : keyword.value.trim(),
      enabled: enabledFilter.value ?? undefined,
      page: page.value,
      size,
    })
    users.value = result.items
    total.value = result.total
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    loading.value = false
  }
}

async function loadRoles(): Promise<void> {
  try {
    const result = await iamApi.listRoles()
    roles.value = result.items
  } catch (error) {
    ElMessage.error(errorText(error))
  }
}

function roleNames(ids?: string[]): string[] {
  if (ids == null || ids.length === 0) {
    return []
  }
  return ids
    .map((id) => roles.value.find((role) => role.id === id)?.name ?? id)
    .filter((name) => name !== '')
}

function openDialog(user?: User): void {
  form.id = user?.id ?? null
  form.username = user?.username ?? ''
  form.displayName = user?.displayName ?? ''
  form.email = user?.email ?? ''
  form.phone = user?.phone ?? ''
  form.password = ''
  form.enabled = user?.enabled !== false
  form.roleIds = [...(user?.roleIds ?? [])]
  form.version = user?.version ?? null
  dialog.value = true
}

async function save(): Promise<void> {
  if (form.username.trim() === '') {
    ElMessage.warning('请填写用户名')
    return
  }
  if (form.id == null && form.password.trim().length < 8) {
    ElMessage.warning('初始密码至少 8 位')
    return
  }
  saving.value = true
  try {
    const body = {
      username: form.username.trim(),
      displayName: form.displayName.trim() === '' ? null : form.displayName.trim(),
      email: form.email.trim() === '' ? null : form.email.trim(),
      phone: form.phone.trim() === '' ? null : form.phone.trim(),
      password: form.password.trim() === '' ? null : form.password,
      enabled: form.enabled,
      roleIds: form.roleIds,
      version: form.version,
    }
    if (form.id == null) {
      await iamApi.createUser(body)
    } else {
      await iamApi.updateUser(form.id, body)
    }
    dialog.value = false
    ElMessage.success('用户已保存')
    await load()
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    saving.value = false
  }
}

async function remove(user: User): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除用户「${user.username}」？`, '删除确认', { type: 'warning' })
    await iamApi.deleteUser(user.id)
    ElMessage.success('已删除')
    await load()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(errorText(error))
    }
  }
}

onMounted(async () => {
  await Promise.all([load(), loadRoles()])
})
</script>

<style scoped>
.hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.tag {
  margin-right: 4px;
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
