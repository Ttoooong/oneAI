<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">团队与邀请</h1>
        <p class="page-sub">邀请链接可以发给已注册或未注册的同事，未注册用户打开链接后完成注册即自动加入本工作空间。</p>
      </div>
      <div class="page-actions">
        <button class="btn" :disabled="loading" @click="load">刷新</button>
        <button class="btn btn-primary" @click="openCreate">生成邀请链接</button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="notice" class="alert alert-success">{{ notice }}</div>

    <div class="card">
      <table>
        <thead>
          <tr>
            <th>邀请链接</th>
            <th>邮箱限制</th>
            <th>角色</th>
            <th>状态</th>
            <th>过期时间</th>
            <th></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="invite in invites" :key="invite.id">
            <td>
              <div class="row">
                <span class="mono link">{{ inviteUrl(invite.token) }}</span>
                <button class="btn btn-sm" @click="copy(invite.token)">复制</button>
              </div>
            </td>
            <td>{{ invite.email || '不限邮箱' }}</td>
            <td>{{ invite.role === 'ADMIN' ? '管理员' : '成员' }}</td>
            <td>
              <span :class="['tag', statusClass(invite.status)]">{{ statusText(invite.status) }}</span>
            </td>
            <td class="muted">{{ formatTime(invite.expiresAt) }}</td>
            <td>
              <button
                v-if="invite.status === 'PENDING'"
                class="btn btn-sm btn-danger"
                @click="revoke(invite.id)"
              >
                撤销
              </button>
            </td>
          </tr>
          <tr v-if="!invites.length">
            <td colspan="6" class="empty">还没有邀请链接，生成一个发给同事吧。</td>
          </tr>
        </tbody>
      </table>
    </div>

    <div class="section-title">当前工作空间</div>
    <div class="card card-pad">
      <div class="row">
        <div>
          <div class="ws-name">{{ auth.tenantName }}</div>
          <div class="muted mono">{{ auth.tenant?.slug }}</div>
        </div>
        <span class="space" />
        <span class="tag">{{ auth.user?.role === 'OWNER' ? '所有者' : auth.user?.role === 'ADMIN' ? '管理员' : '成员' }}</span>
      </div>
    </div>

    <div v-if="showCreate" class="modal-mask" @click.self="showCreate = false">
      <div class="modal">
        <h3>生成邀请链接</h3>
        <div v-if="createError" class="alert alert-error">{{ createError }}</div>
        <div class="field">
          <label for="invite-email">限定邮箱（可选）</label>
          <input id="invite-email" v-model="form.email" class="input" type="email" placeholder="留空表示任何人都可以使用" />
        </div>
        <div class="form-grid">
          <div class="field">
            <label for="invite-role">角色</label>
            <select id="invite-role" v-model="form.role" class="select">
              <option value="MEMBER">成员</option>
              <option value="ADMIN">管理员</option>
            </select>
          </div>
          <div class="field">
            <label for="invite-days">有效期（天）</label>
            <input id="invite-days" v-model.number="form.expireDays" class="input" type="number" min="1" max="90" />
          </div>
        </div>
        <div class="row">
          <span class="space" />
          <button class="btn" @click="showCreate = false">取消</button>
          <button class="btn btn-primary" :disabled="creating" @click="create">
            <span v-if="creating" class="spinner"></span>
            生成
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ApiRequestError } from '@/api/client'
import { workspaceApi } from '@/api/workspace'
import { useAuthStore } from '@/stores/auth'
import type { Invite } from '@/api/types'

const auth = useAuthStore()

const invites = ref<Invite[]>([])
const loading = ref(false)
const error = ref('')
const notice = ref('')
const showCreate = ref(false)
const creating = ref(false)
const createError = ref('')
const form = reactive({ email: '', role: 'MEMBER', expireDays: 7 })

onMounted(load)

async function load() {
  loading.value = true
  error.value = ''
  try {
    invites.value = await workspaceApi.invites()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载邀请失败'
  } finally {
    loading.value = false
  }
}

function openCreate() {
  form.email = ''
  form.role = 'MEMBER'
  form.expireDays = 7
  createError.value = ''
  showCreate.value = true
}

async function create() {
  creating.value = true
  createError.value = ''
  try {
    await workspaceApi.createInvite({
      email: form.email.trim() || undefined,
      role: form.role,
      expireDays: form.expireDays
    })
    showCreate.value = false
    notice.value = '邀请链接已生成，复制发给同事即可'
    await load()
  } catch (ex) {
    createError.value = ex instanceof ApiRequestError ? ex.message : '生成失败'
  } finally {
    creating.value = false
  }
}

async function revoke(inviteId: string) {
  error.value = ''
  try {
    await workspaceApi.revokeInvite(inviteId)
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '撤销失败'
  }
}

function inviteUrl(token: string) {
  if (typeof window === 'undefined') {
    return `/invite/${token}`
  }
  return `${window.location.origin}/invite/${token}`
}

async function copy(token: string) {
  notice.value = ''
  try {
    await navigator.clipboard.writeText(inviteUrl(token))
    notice.value = '邀请链接已复制'
  } catch {
    notice.value = inviteUrl(token)
  }
}

function statusText(status: string) {
  return { PENDING: '待接受', ACCEPTED: '已接受', REVOKED: '已撤销', EXPIRED: '已过期' }[status] || status
}

function statusClass(status: string) {
  if (status === 'PENDING') {
    return 'tag-processing'
  }
  if (status === 'ACCEPTED') {
    return 'tag-ready'
  }
  return 'tag-failed'
}

function formatTime(value: string) {
  return new Date(value).toLocaleString()
}
</script>

<style scoped>
.link {
  display: inline-block;
  max-width: 360px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ws-name {
  font-weight: 600;
}
</style>
