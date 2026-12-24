<template>
  <div class="login-page">
    <form class="login-card" @submit.prevent="submit">
      <h1 class="login-title">BMS Platform</h1>
      <p class="login-subtitle">楼控 + 能耗 + 可视化综合平台</p>
      <label class="field">
        <span>用户名</span>
        <input v-model.trim="username" name="username" autocomplete="username" />
      </label>
      <label class="field">
        <span>密码</span>
        <input
          v-model="password"
          type="password"
          name="password"
          autocomplete="current-password"
        />
      </label>
      <p v-if="errorMessage != null" class="login-error" role="alert">{{ errorMessage }}</p>
      <button class="login-submit" type="submit" :disabled="submitting">
        {{ submitting ? '登录中…' : '登录' }}
      </button>
    </form>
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
  background: var(--bms-bg-muted);
}

.login-card {
  width: 320px;
  padding: 28px 24px;
  border: 1px solid var(--bms-border);
  border-radius: 8px;
  background: var(--bms-bg);
}

.login-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
}

.login-subtitle {
  margin: 6px 0 20px;
  font-size: 12px;
  color: var(--bms-text-secondary);
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 14px;
  font-size: 13px;
  color: var(--bms-text-secondary);
}

.field input {
  height: 34px;
  padding: 0 10px;
  border: 1px solid var(--bms-border);
  border-radius: 4px;
  font-size: 14px;
  color: var(--bms-text);
}

.login-error {
  margin: 0 0 12px;
  font-size: 12px;
  color: #b91c1c;
}

.login-submit {
  width: 100%;
  height: 36px;
  border: none;
  border-radius: 4px;
  background: #2563eb;
  color: #ffffff;
  font-size: 14px;
  cursor: pointer;
}

.login-submit:disabled {
  opacity: 0.6;
  cursor: default;
}
</style>
