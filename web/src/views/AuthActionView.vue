<template>
  <div>
    <h2 class="auth-title">{{ title }}</h2>
    <p class="auth-sub">{{ subtitle }}</p>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="message" class="alert alert-success">{{ message }}</div>

    <form v-if="mode === 'forgot'" @submit.prevent="submitForgot">
      <div class="field">
        <label for="forgot-email">注册邮箱</label>
        <input id="forgot-email" v-model="email" class="input" type="email" required />
      </div>
      <button class="btn btn-primary block" :disabled="loading">
        <span v-if="loading" class="spinner"></span>
        发送重置链接
      </button>
      <p class="switch"><RouterLink to="/login">返回登录</RouterLink></p>
    </form>

    <form v-else-if="mode === 'reset'" @submit.prevent="submitReset">
      <div class="field">
        <label for="reset-password">新密码</label>
        <input id="reset-password" v-model="password" class="input" type="password" minlength="8" required />
        <p class="hint">至少 8 位</p>
      </div>
      <button class="btn btn-primary block" :disabled="loading || !token">
        <span v-if="loading" class="spinner"></span>
        重置密码
      </button>
      <p v-if="!token" class="hint">链接缺少 token，请从邮件中的完整链接打开。</p>
      <p class="switch"><RouterLink to="/login">返回登录</RouterLink></p>
    </form>

    <div v-else>
      <div v-if="loading" class="empty"><span class="spinner"></span> 正在验证...</div>
      <RouterLink v-else class="btn btn-primary block" to="/login">去登录</RouterLink>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ApiRequestError } from '@/api/client'
import { accountApi } from '@/api/workspace'

const route = useRoute()
const mode = computed(() => String(route.meta.mode || 'forgot'))

const email = ref('')
const password = ref('')
const token = ref(String(route.query.token || ''))
const loading = ref(false)
const error = ref('')
const message = ref('')

const title = computed(() => {
  if (mode.value === 'reset') {
    return '重置密码'
  }
  if (mode.value === 'verify') {
    return '邮箱验证'
  }
  return '找回密码'
})

const subtitle = computed(() => {
  if (mode.value === 'reset') {
    return '设置新密码后即可使用原邮箱登录'
  }
  if (mode.value === 'verify') {
    return '验证通过后账号状态会更新为已激活'
  }
  return '输入注册邮箱，我们会发送一封重置邮件'
})

onMounted(async () => {
  if (mode.value !== 'verify') {
    return
  }
  if (!token.value) {
    error.value = '链接缺少 token'
    return
  }
  loading.value = true
  try {
    const result = await accountApi.verifyEmail(token.value)
    message.value = result.message
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '验证失败'
  } finally {
    loading.value = false
  }
})

async function submitForgot() {
  loading.value = true
  error.value = ''
  message.value = ''
  try {
    const result = await accountApi.forgotPassword(email.value.trim())
    message.value = result.message
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '发送失败'
  } finally {
    loading.value = false
  }
}

async function submitReset() {
  loading.value = true
  error.value = ''
  message.value = ''
  try {
    const result = await accountApi.resetPassword(token.value, password.value)
    message.value = result.message
    password.value = ''
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '重置失败'
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.auth-title {
  margin: 0 0 6px;
  font-size: 20px;
}

.auth-sub {
  margin: 0 0 18px;
  color: var(--text-muted);
  font-size: 13px;
}

.block {
  width: 100%;
}

.hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--text-muted);
}

.switch {
  margin: 16px 0 0;
  text-align: center;
  font-size: 13px;
  color: var(--text-muted);
}
</style>
