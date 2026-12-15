<template>
  <form @submit.prevent="submit">
    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="!token" class="alert alert-error">链接缺少令牌，请重新申请重置邮件。</div>
    <div class="field">
      <label for="password">新密码</label>
      <input id="password" v-model="password" class="input" type="password" minlength="8" required />
      <p class="hint">至少 8 位</p>
    </div>
    <button class="btn btn-primary block" type="submit" :disabled="loading || !token">
      {{ loading ? '提交中…' : '重置密码' }}
    </button>
    <p class="switch"><RouterLink to="/login">返回登录</RouterLink></p>
  </form>
</template>

<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { ApiRequestError, post } from '@/api/client'

const route = useRoute()
const router = useRouter()
const token = typeof route.query.token === 'string' ? route.query.token : ''
const password = ref('')
const loading = ref(false)
const error = ref('')

async function submit() {
  error.value = ''
  loading.value = true
  try {
    await post('/auth/password/reset', { token, password: password.value })
    router.replace({ name: 'login' })
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '重置失败，请重新申请链接'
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
