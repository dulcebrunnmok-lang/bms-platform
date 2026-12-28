<template>
  <div class="login-page">
    <div class="login-shell">
      <section class="brand-panel">
        <div class="brand-head">
          <span class="brand-mark">B</span>
          <div class="brand-text">
            <strong>BMS Platform</strong>
            <small>楼宇自控管理平台</small>
          </div>
        </div>
        <h1 class="brand-title">楼控、能耗与可视化，统一在一个工作台</h1>
        <p class="brand-desc">
          从网关采集、空间设备台账到组态画面与能耗分项，全链路的配置与查看都在同一套平台内完成。
        </p>
        <ul class="brand-points">
          <li>实时监控与报警联动</li>
          <li>组态画面与楼层平面图</li>
          <li>能耗分项分析与报表</li>
        </ul>
      </section>

      <el-form
        ref="formRef"
        class="login-card"
        :model="form"
        :rules="rules"
        label-position="top"
        @submit.prevent="submit"
      >
        <div>
          <h2 class="login-title">登录</h2>
          <p class="login-subtitle">使用平台账号进入工作台</p>
        </div>

        <el-alert
          v-if="errorMessage != null"
          class="login-alert"
          type="error"
          :title="errorMessage"
          :closable="false"
          show-icon
        />
        <el-alert
          v-if="capsLock"
          class="login-alert"
          type="warning"
          title="大写锁定已开启，请注意密码大小写"
          :closable="false"
          show-icon
        />

        <el-form-item label="用户名" prop="username">
          <el-input
            v-model.trim="form.username"
            name="username"
            autocomplete="username"
            placeholder="请输入用户名"
            size="large"
            maxlength="64"
            clearable
            @keyup.enter="submit"
          />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input
            v-model="form.password"
            type="password"
            name="password"
            autocomplete="current-password"
            placeholder="请输入密码"
            size="large"
            maxlength="128"
            show-password
            @keyup="onPasswordKeyup"
            @keyup.enter="submit"
          />
        </el-form-item>

        <div class="login-options">
          <el-checkbox v-model="remember">记住用户名</el-checkbox>
          <span class="hint">忘记密码请联系管理员重置</span>
        </div>

        <el-button
          class="login-submit"
          type="primary"
          size="large"
          native-type="submit"
          :loading="submitting"
        >
          {{ submitting ? '登录中…' : '登录' }}
        </el-button>
        <p class="login-foot">登录后按角色权限展示可访问的模块</p>
      </el-form>
    </div>
  </div>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import type { FormInstance, FormRules } from 'element-plus'

import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const REMEMBER_KEY = 'bms.login.username'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const formRef = ref<FormInstance>()

const remembered = readRemembered()

const form = reactive({ username: remembered, password: '' })

const remember = ref(remembered !== '')

const submitting = ref(false)

const capsLock = ref(false)

const errorMessage = ref<string | null>(null)

const rules: FormRules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}

async function submit(): Promise<void> {
  if (submitting.value || formRef.value == null) {
    return
  }
  errorMessage.value = null
  if (form.username === '' && form.password === '') {
    errorMessage.value = '请输入用户名和密码'
    return
  }
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) {
    return
  }
  submitting.value = true
  try {
    await auth.login(form.username, form.password)
    if (remember.value) {
      writeRemembered(form.username)
    } else {
      clearRemembered()
    }
    ElMessage.success('登录成功')
    await router.push(safeRedirect())
  } catch (error) {
    errorMessage.value = error instanceof ApiError ? error.message : '登录失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}

/** 只接受站内相对路径，避免被 redirect 参数带到外部地址。 */
function safeRedirect(): string {
  const redirect = route.query.redirect
  if (typeof redirect !== 'string' || !redirect.startsWith('/') || redirect.startsWith('//')) {
    return '/monitor'
  }
  return redirect
}

function onPasswordKeyup(event: KeyboardEvent): void {
  capsLock.value = event.getModifierState?.('CapsLock') ?? false
}

function readRemembered(): string {
  try {
    return localStorage.getItem(REMEMBER_KEY) ?? ''
  } catch {
    return ''
  }
}

function writeRemembered(name: string): void {
  try {
    localStorage.setItem(REMEMBER_KEY, name)
  } catch {
    // 隐私模式下写入失败不影响登录
  }
}

function clearRemembered(): void {
  try {
    localStorage.removeItem(REMEMBER_KEY)
  } catch {
    // 忽略
  }
}
</script>

<style scoped>
.login-page {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 100vh;
  padding: 32px 24px;
  background:
    radial-gradient(circle at 12% 18%, rgba(37, 99, 235, 0.1), transparent 46%),
    radial-gradient(circle at 88% 82%, rgba(37, 99, 235, 0.08), transparent 42%),
    var(--bms-bg-muted);
}

.login-shell {
  display: grid;
  grid-template-columns: minmax(0, 1.05fr) minmax(0, 0.95fr);
  width: 100%;
  max-width: 920px;
  border: 1px solid var(--bms-border);
  border-radius: var(--bms-radius);
  background: var(--bms-bg);
  box-shadow: var(--bms-shadow);
  overflow: hidden;
}

.brand-panel {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 36px 34px;
  color: #e2e8f0;
  background: linear-gradient(155deg, var(--bms-bg-sidebar), var(--bms-primary-hover));
}

.brand-head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.brand-mark {
  display: grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 9px;
  background: rgba(255, 255, 255, 0.16);
  font-weight: 700;
  color: #ffffff;
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.3;
}

.brand-text strong {
  font-size: 14px;
}

.brand-text small {
  font-size: 11px;
  color: var(--bms-text-sidebar);
}

.brand-title {
  margin: 8px 0 0;
  font-size: 22px;
  font-weight: 600;
  line-height: 1.4;
  color: #ffffff;
  letter-spacing: -0.01em;
}

.brand-desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--bms-text-sidebar);
}

.brand-points {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: auto 0 0;
  padding: 0;
  list-style: none;
  font-size: 13px;
  color: #cbd5e1;
}

.brand-points li {
  position: relative;
  padding-left: 16px;
}

.brand-points li::before {
  content: '';
  position: absolute;
  top: 8px;
  left: 0;
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--bms-primary);
}

.login-card {
  display: flex;
  flex-direction: column;
  gap: 14px;
  padding: 40px 36px;
}

.login-card :deep(.el-form-item) {
  margin-bottom: 0;
}

.login-card :deep(.el-form-item__label) {
  padding-bottom: 4px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.login-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--bms-text);
}

.login-subtitle {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--bms-text-secondary);
}

.login-alert {
  margin-bottom: 2px;
}

.login-options {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.login-submit {
  width: 100%;
  margin-top: 2px;
}

.login-foot {
  margin: 0;
  font-size: 12px;
  color: var(--bms-text-muted);
  text-align: center;
}

@media (max-width: 880px) {
  .login-shell {
    grid-template-columns: minmax(0, 1fr);
    max-width: 420px;
  }

  .brand-panel {
    gap: 10px;
    padding: 26px 24px;
  }

  .brand-title {
    font-size: 18px;
  }

  .brand-points {
    display: none;
  }

  .login-card {
    padding: 28px 24px;
  }
}
</style>
