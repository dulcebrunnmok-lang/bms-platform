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

      <form class="login-card" @submit.prevent="submit">
        <h2 class="login-title">登录</h2>
        <p class="login-subtitle">使用平台账号进入工作台</p>

        <el-alert
          v-if="errorMessage != null"
          class="login-alert"
          type="error"
          :closable="false"
          show-icon
        >
          {{ errorMessage }}
        </el-alert>

        <label class="field">
          <span>用户名</span>
          <input
            v-model.trim="username"
            name="username"
            autocomplete="username"
            placeholder="请输入用户名"
          />
        </label>
        <label class="field">
          <span>密码</span>
          <input
            v-model="password"
            type="password"
            name="password"
            autocomplete="current-password"
            placeholder="请输入密码"
          />
        </label>

        <button class="login-submit" type="submit" :disabled="submitting">
          {{ submitting ? '登录中…' : '登录' }}
        </button>
        <p class="login-foot">登录后按角色权限展示可访问的模块</p>
      </form>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { ApiError } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const username = ref('')
const password = ref('')
const submitting = ref(false)
const errorMessage = ref<string | null>(null)

async function submit(): Promise<void> {
  errorMessage.value = null
  if (username.value === '' || password.value === '') {
    errorMessage.value = '请输入用户名和密码'
    return
  }
  submitting.value = true
  try {
    await auth.login(username.value, password.value)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/monitor'
    await router.push(redirect)
  } catch (error) {
    errorMessage.value =
      error instanceof ApiError ? error.message : '登录失败，请稍后重试'
  } finally {
    submitting.value = false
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

.login-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--bms-text);
}

.login-subtitle {
  margin: -6px 0 4px;
  font-size: 13px;
  color: var(--bms-text-secondary);
}

.login-alert {
  margin-bottom: 2px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field input {
  height: 38px;
  padding: 0 12px;
  border: 1px solid var(--bms-border);
  border-radius: var(--el-border-radius-base);
  background: var(--bms-bg);
  color: var(--bms-text);
  font-size: 14px;
  outline: none;
  transition: border-color 0.15s ease;
}

.field input::placeholder {
  color: var(--bms-text-muted);
}

.field input:focus {
  border-color: var(--bms-primary);
}

.login-submit {
  height: 40px;
  margin-top: 4px;
  border: 1px solid var(--bms-primary);
  border-radius: var(--el-border-radius-base);
  background: var(--bms-primary);
  color: #ffffff;
  font-size: 14px;
  font-weight: 500;
  cursor: pointer;
  transition: background 0.15s ease;
}

.login-submit:hover:not(:disabled) {
  border-color: var(--bms-primary-hover);
  background: var(--bms-primary-hover);
}

.login-submit:disabled {
  opacity: 0.6;
  cursor: not-allowed;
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
