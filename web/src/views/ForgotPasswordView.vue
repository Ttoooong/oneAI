<template>
  <form @submit.prevent="submit">
    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="sent" class="alert alert-success">{{ sent }}</div>
    <div class="field">
      <label for="email">注册邮箱</label>
      <input id="email" v-model="email" class="input" type="email" required />
      <p class="hint">我们会向该邮箱发送重置链接，1 小时内有效。</p>
    </div>
    <button class="btn btn-primary block" type="submit" :disabled="loading">
      {{ loading ? '发送中…' : '发送重置链接' }}
    </button>
    <p class="switch"><RouterLink to="/login">返回登录</RouterLink></p>
  </form>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink } from 'vue-router'
import { ApiRequestError, post } from '@/api/client'

const email = ref('')
const loading = ref(false)
const error = ref('')
const sent = ref('')

async function submit() {
  error.value = ''
  sent.value = ''
  loading.value = true
  try {
    const result = await post<{ message: string }>('/auth/password/forgot', { email: email.value.trim() })
    sent.value = result.message || '如果该邮箱存在，重置邮件已发送'
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '发送失败，请稍后重试'
  } finally {
    loading.value = false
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
}
</style>
