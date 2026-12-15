<template>
  <form @submit.prevent="submit">
    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div class="field">
      <label for="email">邮箱</label>
      <input id="email" v-model="email" class="input" type="email" autocomplete="username" required />
    </div>
    <div class="field">
      <label for="password">密码</label>
      <input
        id="password"
        v-model="password"
        class="input"
        type="password"
        autocomplete="current-password"
        required
      />
    </div>
    <button class="btn btn-primary block" type="submit" :disabled="loading">
      <span v-if="loading" class="spinner"></span>
      {{ loading ? '登录中...' : '登录' }}
    </button>
    <button class="btn block mt-16" type="button" :disabled="oauthLoading" @click="githubLogin">
      {{ oauthLoading ? '跳转中…' : '使用 GitHub 登录' }}
    </button>
    <p v-if="oauthError" class="hint center">{{ oauthError }}</p>
    <p class="switch">
      <RouterLink to="/forgot-password">忘记密码？</RouterLink>
      · 还没有账号？<RouterLink to="/register">立即注册</RouterLink>
    </p>
  </form>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiRequestError, get } from '@/api/client'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()
const route = useRoute()

const email = ref('')
const password = ref('')
const error = ref('')
const loading = ref(false)
const oauthLoading = ref(false)
const oauthError = ref('')

async function submit() {
  error.value = ''
  loading.value = true
  try {
    await auth.login(email.value.trim(), password.value)
    const redirect = typeof route.query.redirect === 'string' ? route.query.redirect : '/chat'
    router.replace(redirect)
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '登录失败，请稍后重试'
  } finally {
    loading.value = false
  }
}
async function githubLogin() {
  oauthError.value = ''
  oauthLoading.value = true
  try {
    const result = await get<{ url: string; enabled: boolean }>('/auth/oauth/github/authorize')
    if (!result.enabled || !result.url) {
      oauthError.value = 'GitHub 登录暂未配置'
      return
    }
    const state = new URL(result.url).searchParams.get('state') || ''
    sessionStorage.setItem('oauth_state', state)
    window.location.href = result.url
  } catch (ex) {
    oauthError.value = ex instanceof ApiRequestError ? ex.message : 'GitHub 登录暂未配置'
  } finally {
    oauthLoading.value = false
  }
}
</script>

<style scoped>
.block {
  width: 100%;
}

.switch {
  margin: 16px 0 0;
  text-align: center;
  font-size: 13px;
  color: var(--text-muted);
}

.center {
  text-align: center;
}
</style>
