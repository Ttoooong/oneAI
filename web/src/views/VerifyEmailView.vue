<template>
  <div>
    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-else-if="done" class="alert alert-success">{{ done }}</div>
    <div v-else class="muted">正在验证邮箱…</div>
    <p class="switch"><RouterLink to="/login">前往登录</RouterLink></p>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ApiRequestError, post } from '@/api/client'

const route = useRoute()
const token = typeof route.query.token === 'string' ? route.query.token : ''
const done = ref('')
const error = ref('')

onMounted(async () => {
  if (!token) {
    error.value = '链接缺少令牌，请重新发起验证。'
    return
  }
  try {
    const result = await post<{ message: string }>('/auth/email/verify', { token })
    done.value = result.message || '邮箱验证成功'
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '验证失败或链接已过期'
  }
})
</script>

<style scoped>
.switch {
  margin: 16px 0 0;
  text-align: center;
  font-size: 13px;
}
</style>
