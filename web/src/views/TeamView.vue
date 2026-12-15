<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">团队与权限</h1>
        <p class="page-sub">管理当前工作空间成员。OWNER 拥有全部权限，ADMIN 可管理成员与发布应用，MEMBER 可使用资源。</p>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="notice" class="alert alert-success">{{ notice }}</div>

    <section class="card card-pad">
      <h2 class="section-title">邀请成员</h2>
      <div class="invite-row">
        <input v-model="email" class="input" type="email" placeholder="对方注册邮箱" />
        <select v-model="role" class="input role-select">
          <option value="MEMBER">成员</option>
          <option value="ADMIN">管理员</option>
        </select>
        <button class="btn btn-primary" :disabled="inviting || !email.trim()" @click="invite">
          {{ inviting ? '邀请中…' : '邀请' }}
        </button>
      </div>
      <p class="hint muted">只能邀请已注册账号；未注册的人请使用下方邀请链接。</p>
    </section>

    <section class="card card-pad">
      <h2 class="section-title">邀请链接</h2>
      <p class="hint muted">未注册用户也能凭链接注册并加入；可限定邮箱与有效期，角色随链接生效。</p>
      <div class="invite-row">
        <input v-model="linkEmail" class="input" type="email" placeholder="限定邮箱（可留空）" />
        <select v-model="linkRole" class="input role-select">
          <option value="MEMBER">成员</option>
          <option value="ADMIN">管理员</option>
        </select>
        <select v-model.number="linkDays" class="input role-select">
          <option :value="1">1 天有效</option>
          <option :value="7">7 天有效</option>
          <option :value="30">30 天有效</option>
        </select>
        <button class="btn btn-primary" :disabled="creatingLink" @click="createInvite">
          {{ creatingLink ? '生成中…' : '生成链接' }}
        </button>
      </div>

      <table v-if="inviteLinks.length" class="mt-16">
        <thead>
          <tr>
            <th>角色</th>
            <th>限定邮箱</th>
            <th>状态</th>
            <th>过期时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="invite in inviteLinks" :key="invite.id">
            <td>{{ invite.role === 'ADMIN' ? '管理员' : '成员' }}</td>
            <td class="muted">{{ invite.email || '不限邮箱' }}</td>
            <td>
              <span v-if="invite.usedAt" class="tag">已使用</span>
              <span v-else class="tag tag-ok">可用</span>
            </td>
            <td class="muted">{{ formatTime(invite.expiresAt) }}</td>
            <td class="row">
              <button class="btn btn-sm" @click="copyInvite(invite)">复制链接</button>
              <button class="btn btn-sm btn-danger" @click="revokeInvite(invite)">撤销</button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">还没有邀请链接</div>
    </section>

    <section class="card card-pad">
      <div class="head-row">
        <h2 class="section-title">成员（{{ members.length }}）</h2>
        <span class="tag">我的角色：{{ auth.role || '—' }}</span>
      </div>

      <table v-if="members.length">
        <thead>
          <tr>
            <th>成员</th>
            <th>邮箱</th>
            <th>角色</th>
            <th>加入时间</th>
            <th>操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="member in members" :key="member.id">
            <td>
              <div class="member-name">{{ member.displayName }}</div>
            </td>
            <td class="muted">{{ member.email }}</td>
            <td>
              <span v-if="member.role === 'OWNER'" class="tag tag-owner">所有者</span>
              <select
                v-else
                class="input role-select"
                :value="member.role"
                :disabled="!canManage"
                @change="changeRole(member, ($event.target as HTMLSelectElement).value)"
              >
                <option value="ADMIN">管理员</option>
                <option value="MEMBER">成员</option>
              </select>
            </td>
            <td class="muted">{{ formatTime(member.createdAt) }}</td>
            <td>
              <button
                v-if="member.role !== 'OWNER' && member.userId !== auth.userId && canManage"
                class="btn btn-sm btn-danger"
                @click="remove(member)"
              >移除</button>
              <span v-else class="muted">—</span>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-else class="empty">暂无成员</div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiRequestError, del, get, post, put } from '@/api/client'
import { useAuthStore } from '@/stores/auth'
import type { InviteLink, TenantMember } from '@/api/types'

const auth = useAuthStore()
const members = ref<TenantMember[]>([])
const inviteLinks = ref<InviteLink[]>([])
const email = ref('')
const role = ref('MEMBER')
const inviting = ref(false)
const linkEmail = ref('')
const linkRole = ref('MEMBER')
const linkDays = ref(7)
const creatingLink = ref(false)
const error = ref('')
const notice = ref('')

const canManage = computed(() => auth.role === 'OWNER' || auth.role === 'ADMIN')

onMounted(load)

async function load() {
  error.value = ''
  try {
    members.value = await get<TenantMember[]>('/tenant/members')
  } catch (err) {
    error.value = err instanceof ApiRequestError ? err.message : '加载成员失败'
  }
  if (canManage.value) {
    try {
      inviteLinks.value = await get<InviteLink[]>('/tenant/invites')
    } catch {
      inviteLinks.value = []
    }
  }
}

async function createInvite() {
  creatingLink.value = true
  error.value = ''
  notice.value = ''
  try {
    const invite = await post<InviteLink>('/tenant/invites', {
      email: linkEmail.value.trim() || undefined,
      role: linkRole.value,
      expiresInDays: linkDays.value
    })
    inviteLinks.value = [invite, ...inviteLinks.value]
    linkEmail.value = ''
    notice.value = '邀请链接已生成，点击「复制链接」分享给对方'
  } catch (err) {
    error.value = err instanceof ApiRequestError ? err.message : '生成邀请链接失败'
  } finally {
    creatingLink.value = false
  }
}

async function copyInvite(invite: InviteLink) {
  const url = `${window.location.origin}${invite.invitePath}`
  try {
    await navigator.clipboard.writeText(url)
    notice.value = '链接已复制：' + url
  } catch {
    notice.value = url
  }
}

async function revokeInvite(invite: InviteLink) {
  if (!window.confirm('确定撤销该邀请链接？')) {
    return
  }
  try {
    await del<void>(`/tenant/invites/${invite.id}`)
    inviteLinks.value = inviteLinks.value.filter((item) => item.id !== invite.id)
  } catch (err) {
    error.value = err instanceof ApiRequestError ? err.message : '撤销失败'
  }
}

async function invite() {
  inviting.value = true
  error.value = ''
  notice.value = ''
  try {
    const member = await post<TenantMember>('/tenant/members', {
      email: email.value.trim(),
      role: role.value
    })
    notice.value = `已邀请 ${member.displayName || member.email}`
    email.value = ''
    await load()
  } catch (err) {
    error.value = err instanceof ApiRequestError ? err.message : '邀请失败'
  } finally {
    inviting.value = false
  }
}

async function changeRole(member: TenantMember, next: string) {
  if (next === member.role) {
    return
  }
  error.value = ''
  try {
    await put<TenantMember>(`/tenant/members/${member.id}`, { role: next })
    notice.value = `已将 ${member.displayName} 的角色改为 ${next === 'ADMIN' ? '管理员' : '成员'}`
    await load()
  } catch (err) {
    error.value = err instanceof ApiRequestError ? err.message : '修改角色失败'
    await load()
  }
}

async function remove(member: TenantMember) {
  if (!window.confirm(`确定移除成员「${member.displayName}」？`)) {
    return
  }
  error.value = ''
  try {
    await del<void>(`/tenant/members/${member.id}`)
    notice.value = '成员已移除'
    await load()
  } catch (err) {
    error.value = err instanceof ApiRequestError ? err.message : '移除失败'
  }
}

function formatTime(value: string | null) {
  return value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '-'
}
</script>

<style scoped>
.section-title {
  margin: 0 0 14px;
  font-size: 15px;
  font-weight: 600;
}

.invite-row {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
}

.invite-row .input {
  max-width: 320px;
}

.role-select {
  max-width: 130px;
}

.hint {
  margin: 10px 0 0;
  font-size: 12px;
}

.head-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 12px;
}

.head-row .section-title {
  margin: 0;
}

.member-name {
  font-weight: 500;
}

.tag-owner {
  background: #fef3c7;
  color: #b45309;
}

.muted {
  color: var(--text-muted);
}
</style>
