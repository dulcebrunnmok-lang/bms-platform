<template>
  <section class="page">
    <header class="page-head">
      <div>
        <h2 class="page-title">角色权限</h2>
        <p class="page-subtitle">维护角色及其权限码，用户通过角色获得功能权限</p>
      </div>
      <div class="toolbar">
        <el-button @click="load">刷新</el-button>
        <el-button type="primary" @click="openDialog()">新增角色</el-button>
      </div>
    </header>

    <section class="panel">
      <div class="panel-head">
        <h3 class="panel-title">角色列表</h3>
        <span class="hint">共 {{ roles.length }} 个角色</span>
      </div>
      <div class="panel-body">
        <el-table v-loading="loading" :data="roles" size="small" border empty-text="暂无角色">
          <el-table-column prop="code" label="编码" width="160" />
          <el-table-column prop="name" label="名称" width="160" />
          <el-table-column prop="description" label="说明" min-width="200" />
          <el-table-column label="权限数" width="90">
            <template #default="{ row }">
              {{ row.permissionCodes?.length ?? 0 }}
            </template>
          </el-table-column>
          <el-table-column label="操作" width="210" fixed="right">
            <template #default="{ row }">
              <el-button link type="primary" @click="openPermissionDialog(row)">配置权限</el-button>
              <el-button link type="primary" @click="openDialog(row)">编辑</el-button>
              <el-button link type="danger" @click="remove(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </section>

    <el-dialog v-model="dialog" :title="form.id == null ? '新增角色' : '编辑角色'" width="480px">
      <el-form :model="form" label-width="88px">
        <el-form-item label="编码" required>
          <el-input
            v-model="form.code"
            :disabled="form.id != null"
            placeholder="小写字母、数字与连字符，如 operator"
          />
        </el-form-item>
        <el-form-item label="名称" required><el-input v-model="form.name" /></el-form-item>
        <el-form-item label="说明">
          <el-input v-model="form.description" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="permissionDialog" title="配置权限码" width="640px">
      <p class="hint">勾选或输入权限码，保存后立即生效</p>
      <el-select
        v-model="permissionCodes"
        multiple
        filterable
        allow-create
        default-first-option
        style="width: 100%"
        placeholder="搜索或输入权限码"
      >
        <el-option-group
          v-for="group in permissionGroups"
          :key="group.label"
          :label="group.label"
        >
          <el-option
            v-for="code in group.codes"
            :key="code"
            :label="code"
            :value="code"
          />
        </el-option-group>
      </el-select>
      <template #footer>
        <el-button @click="permissionDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="savePermissions">保存</el-button>
      </template>
    </el-dialog>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { iamApi, type Role } from '@/api/iam'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const roles = ref<Role[]>([])
const loading = ref(false)
const saving = ref(false)
const dialog = ref(false)
const permissionDialog = ref(false)
const permissionRoleId = ref<string | null>(null)
const permissionCodes = ref<string[]>([])

const form = reactive<{
  id: string | null
  code: string
  name: string
  description: string
  version: number | null
}>({ id: null, code: '', name: '', description: '', version: null })

const permissionGroups = computed(() => {
  const groups = new Map<string, string[]>()
  const all = new Set<string>(auth.permissions)
  for (const role of roles.value) {
    for (const code of role.permissionCodes ?? []) {
      all.add(code)
    }
  }
  for (const code of all) {
    const prefix = code.split(':')[0] ?? 'other'
    const list = groups.get(prefix) ?? []
    list.push(code)
    groups.set(prefix, list)
  }
  return [...groups.entries()]
    .sort((a, b) => a[0].localeCompare(b[0]))
    .map(([label, codes]) => ({ label, codes: codes.sort() }))
})

function errorText(error: unknown): string {
  return error instanceof Error ? error.message : '操作失败'
}

async function load(): Promise<void> {
  loading.value = true
  try {
    const result = await iamApi.listRoles()
    roles.value = result.items
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    loading.value = false
  }
}

function openDialog(role?: Role): void {
  form.id = role?.id ?? null
  form.code = role?.code ?? ''
  form.name = role?.name ?? ''
  form.description = role?.description ?? ''
  form.version = role?.version ?? null
  dialog.value = true
}

async function save(): Promise<void> {
  if (form.code.trim() === '' || form.name.trim() === '') {
    ElMessage.warning('请填写编码与名称')
    return
  }
  saving.value = true
  try {
    const body = {
      code: form.code.trim(),
      name: form.name.trim(),
      description: form.description.trim() === '' ? null : form.description.trim(),
      version: form.version,
    }
    if (form.id == null) {
      await iamApi.createRole(body)
    } else {
      await iamApi.updateRole(form.id, body)
    }
    dialog.value = false
    ElMessage.success('角色已保存')
    await load()
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    saving.value = false
  }
}

function openPermissionDialog(role: Role): void {
  permissionRoleId.value = role.id
  permissionCodes.value = [...(role.permissionCodes ?? [])]
  permissionDialog.value = true
}

async function savePermissions(): Promise<void> {
  if (permissionRoleId.value == null) {
    return
  }
  saving.value = true
  try {
    await iamApi.setRolePermissions(permissionRoleId.value, permissionCodes.value)
    permissionDialog.value = false
    ElMessage.success('权限已保存')
    await load()
  } catch (error) {
    ElMessage.error(errorText(error))
  } finally {
    saving.value = false
  }
}

async function remove(role: Role): Promise<void> {
  try {
    await ElMessageBox.confirm(`确认删除角色「${role.name}」？`, '删除确认', { type: 'warning' })
    await iamApi.deleteRole(role.id)
    ElMessage.success('已删除')
    await load()
  } catch (error) {
    if (error !== 'cancel' && error !== 'close') {
      ElMessage.error(errorText(error))
    }
  }
}

onMounted(load)
</script>

<style scoped>
.hint {
  font-size: 12px;
  color: var(--bms-text-secondary);
}
</style>
