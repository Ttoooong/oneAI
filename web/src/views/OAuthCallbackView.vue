<template>
  <div>
    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-else class="muted">正在完成第三方登录…</div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiRequestError, post, setToken } from '@/api/client'
import { useAuthStore } from '@/stores/auth'
import type { AuthView } from '@/api/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const error = ref('')

onMounted(async () => {
  const code = typeof route.query.code === 'string' ? route.query.code : ''
  const state = typeof route.query.state === 'string' ? route.query.state : ''
  const expected = sessionStorage.getItem('oauth_state') || ''
  sessionStorage.removeItem('oauth_state')
  if (!code) {
    error.value = '第三方登录未返回授权码'
    return
  }
  try {
    if (expected && state && expected !== state) {
      throw new Error('state 校验失败，请重新登录')
    }
    const result = await post<AuthView>('/auth/oauth/github/callback', { code })
    setToken(result.token)
    auth.user = result.user
    auth.tenant = result.tenant
    auth.ready = true
    router.replace('/chat')
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : (ex as Error).message || '登录失败'
  }
})
</script>
