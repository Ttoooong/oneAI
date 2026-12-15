<template>
  <div class="invite-page">
    <div class="card card-pad invite-card">
      <div v-if="loading" class="empty"><span class="spinner"></span> 正在校验邀请链接...</div>
      <template v-else-if="error">
        <h2 class="invite-title">邀请不可用</h2>
        <p class="muted">{{ error }}</p>
        <RouterLink to="/login" class="btn btn-primary block">返回登录</RouterLink>
      </template>
      <template v-else-if="preview">
        <span class="tag tag-flow">工作空间邀请</span>
        <h2 class="invite-title">加入「{{ preview.tenantName }}」</h2>
        <p class="muted">
          角色：{{ preview.role === 'ADMIN' ? '管理员' : '成员' }}
          <span v-if="preview.email"> · 仅限 {{ preview.email }}</span>
        </p>
        <p class="muted">有效期至 {{ new Date(preview.expiresAt).toLocaleString() }}</p>

        <div v-if="auth.authenticated" class="mt-16">
          <button class="btn btn-primary block" :disabled="accepting" @click="accept">
            <span v-if="accepting" class="spinner"></span>
            接受邀请并切换工作空间
          </button>
        </div>
        <div v-else class="mt-16 actions">
          <RouterLink class="btn btn-primary" :to="{ path: '/register', query: { invite: token } }">
            注册并加入
          </RouterLink>
          <RouterLink class="btn" :to="{ path: '/login', query: { redirect: `/invite/${token}` } }">
            已有账号，先登录
          </RouterLink>
        </div>
      </template>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiRequestError } from '@/api/client'
import { workspaceApi } from '@/api/workspace'
import { useAuthStore } from '@/stores/auth'
import type { InvitePreview } from '@/api/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const token = String(route.params.token || '')

const preview = ref<InvitePreview | null>(null)
const loading = ref(true)
const error = ref('')
const accepting = ref(false)

onMounted(async () => {
  await auth.restore()
  try {
    preview.value = await workspaceApi.previewInvite(token)
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '邀请链接无效'
  } finally {
    loading.value = false
  }
})

async function accept() {
  accepting.value = true
  error.value = ''
  try {
    await auth.acceptInvite(token)
    router.replace('/dashboard')
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '接受邀请失败'
  } finally {
    accepting.value = false
  }
}
</script>

<style scoped>
.invite-page {
  min-height: 100vh;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  background: var(--bg);
}

.invite-card {
  width: 100%;
  max-width: 440px;
}

.invite-title {
  margin: 10px 0 6px;
  font-size: 19px;
}

.block {
  width: 100%;
}

.actions {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
</style>
