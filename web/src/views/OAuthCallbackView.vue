<template>
  <div class="callback">
    <div v-if="loading" class="empty"><span class="spinner"></span> 正在完成登录...</div>
    <template v-else-if="error">
      <div class="alert alert-error">{{ error }}</div>
      <RouterLink class="btn btn-primary block" to="/login">返回登录</RouterLink>
    </template>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiRequestError } from '@/api/client'
import { accountApi } from '@/api/workspace'
import { useAuthStore } from '@/stores/auth'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const loading = ref(true)
const error = ref('')

onMounted(async () => {
  const provider = String(route.query.provider || 'github')
  const code = String(route.query.code || '')
  const state = String(route.query.state || '')
  if (!code) {
    error.value = '缺少授权码，无法完成登录'
    loading.value = false
    return
  }
  try {
    const result = await accountApi.oauthCallback(provider, code, state)
    auth.applyAuth(result)
    router.replace('/dashboard')
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '第三方登录失败'
  } finally {
    loading.value = false
  }
})
</script>

<style scoped>
.callback {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.block {
  width: 100%;
}
</style>
