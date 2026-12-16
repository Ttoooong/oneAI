<template>
  <div class="console">
    <aside class="sidebar">
      <div class="brand">
        <span class="logo">oA</span>
        <div class="brand-text">
          <strong>oneAI</strong>
          <small>智能体编排平台</small>
        </div>
      </div>

      <nav class="nav">
        <div v-for="group in groups" :key="group.title" class="nav-group">
          <div class="nav-title">{{ group.title }}</div>
          <RouterLink v-for="item in group.items" :key="item.to" :to="item.to" class="nav-item">
            <span class="nav-icon">{{ item.icon }}</span>
            <span class="nav-label">{{ item.label }}</span>
          </RouterLink>
        </div>
      </nav>

      <div class="side-foot">
        <div class="tenant tenant-btn" @click="workspaceMenu = !workspaceMenu">
          <span class="avatar">{{ initial }}</span>
          <div class="tenant-text">
            <div class="tenant-name">{{ auth.tenantName || '工作空间' }}</div>
            <div class="tenant-user">{{ auth.displayName || '未登录' }}</div>
          </div>
          <span class="ws-caret">▾</span>
        </div>
        <div v-if="workspaceMenu" class="ws-menu">
          <button
            v-for="ws in workspaces"
            :key="ws.id"
            :class="['ws-item', { active: ws.current }]"
            @click="switchWorkspace(ws.id)"
          >
            <span class="ws-name">{{ ws.name }}</span>
            <span class="ws-role">{{ roleText(ws.role) }}</span>
          </button>
          <RouterLink to="/team" class="ws-item" @click="workspaceMenu = false">
            <span class="ws-name">团队与邀请</span>
            <span class="ws-role">管理</span>
          </RouterLink>
        </div>
        <button class="logout" @click="logout">{{ ui.t('logout') }}</button>
      </div>
    </aside>

    <div class="main-area">
      <header class="topbar">
        <div class="crumb">
          <span class="crumb-root">控制台</span>
          <span class="crumb-sep">/</span>
          <span class="crumb-current">{{ pageTitle }}</span>
        </div>
        <span class="space" />
        <button class="icon-btn" :title="ui.theme === 'light' ? '切换到深色' : '切换到浅色'" @click="ui.toggleTheme()">
          {{ ui.theme === 'light' ? '☾' : '☀' }}
        </button>
        <RouterLink class="icon-btn" to="/settings" title="设置">⚙</RouterLink>
        <span class="env"><i class="env-dot" />本地环境</span>
        <span class="avatar avatar-sm">{{ initial }}</span>
      </header>

      <main class="main">
        <div class="page-shell" :class="{ wide: route.meta.wide }">
          <RouterView />
        </div>
      </main>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { RouterLink, RouterView, useRoute, useRouter } from 'vue-router'
import { workspaceApi } from '@/api/workspace'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import type { Workspace } from '@/api/types'

const auth = useAuthStore()
const ui = useUiStore()
const route = useRoute()
const router = useRouter()

const workspaces = ref<Workspace[]>([])
const workspaceMenu = ref(false)

const groups = computed(() => [
  {
    title: ui.t('platform'),
    items: [
      { to: '/dashboard', label: ui.t('dashboard'), icon: '台' },
      { to: '/workflows', label: ui.t('workflows'), icon: '流' },
      { to: '/agents', label: ui.t('agents'), icon: 'A' },
      { to: '/mcp', label: ui.t('mcp'), icon: 'M' },
      { to: '/skills', label: ui.t('skills'), icon: 'S' },
      { to: '/plugins', label: ui.t('plugins'), icon: 'P' }
    ]
  },
  {
    title: ui.t('resources'),
    items: [
      { to: '/apps', label: ui.t('apps'), icon: '应' },
      { to: '/knowledge-bases', label: ui.t('knowledge'), icon: '知' },
      { to: '/ontology', label: '知识图谱', icon: '谱' },
      { to: '/chat', label: ui.t('chat'), icon: '对' }
    ]
  },
  {
    title: ui.t('developer'),
    items: [
      { to: '/team', label: ui.t('team'), icon: '团' },
      { to: '/settings', label: ui.t('settings'), icon: '设' },
      { to: '/api-keys', label: ui.t('apiKeys'), icon: 'K' },
      { to: '/models', label: '模型路由', icon: '模' },
      { to: '/audit', label: '审计日志', icon: '审' }
    ]
  }
])

const pageTitle = computed(() => String(route.meta.title || '工作台'))
const initial = computed(() => (auth.displayName || 'U').slice(0, 1).toUpperCase())

onMounted(async () => {
  ui.init()
  await auth.restore()
  if (!auth.authenticated) {
    router.replace({ name: 'login' })
    return
  }
  await loadWorkspaces()
})

async function loadWorkspaces() {
  try {
    workspaces.value = await workspaceApi.workspaces()
  } catch {
    workspaces.value = []
  }
}

async function switchWorkspace(tenantId: string) {
  workspaceMenu.value = false
  if (tenantId === auth.tenant?.id) {
    return
  }
  try {
    await auth.switchWorkspace(tenantId)
    // 切换后所有列表都要按新租户重新拉取，直接刷新最稳妥
    window.location.reload()
  } catch {
    await loadWorkspaces()
  }
}

function roleText(role: string) {
  if (role === 'OWNER') {
    return '所有者'
  }
  if (role === 'ADMIN') {
    return '管理员'
  }
  return '成员'
}

function logout() {
  auth.logout()
  router.replace({ name: 'login' })
}
</script>

<style scoped>
.console {
  display: grid;
  grid-template-columns: 248px minmax(0, 1fr);
  min-height: 100vh;
}

.sidebar {
  position: sticky;
  top: 0;
  height: 100vh;
  display: flex;
  flex-direction: column;
  padding: 18px 14px;
  background: linear-gradient(180deg, var(--side-bg) 0%, var(--side-bg-2) 100%);
  color: var(--side-text);
  overflow-y: auto;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 6px 18px;
  border-bottom: 1px solid var(--side-border);
}

.logo {
  width: 34px;
  height: 34px;
  border-radius: 9px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 700;
  letter-spacing: 0.02em;
  color: var(--primary-on);
  background: var(--primary);
  box-shadow: var(--shadow-brand);
  flex-shrink: 0;
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.25;
}

.brand-text strong {
  font-size: 15px;
  letter-spacing: 0.01em;
}

.brand-text small {
  font-size: 11px;
  color: var(--side-text-faint);
}

.nav {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding-top: 16px;
  flex: 1;
}

.nav-group {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.nav-title {
  padding: 0 10px 6px;
  font-size: 10px;
  letter-spacing: 0.14em;
  text-transform: uppercase;
  color: var(--side-text-faint);
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 8px;
  color: var(--side-text-dim);
  font-size: 13.5px;
  transition: background 0.15s, color 0.15s;
}

.nav-item:hover {
  background: var(--side-hover);
  color: var(--side-text);
}

.nav-item.router-link-active {
  background: var(--side-active-bg);
  color: var(--side-active-text);
  font-weight: 500;
}

.nav-item.router-link-active::before {
  content: '';
  position: absolute;
  left: -14px;
  top: 50%;
  transform: translateY(-50%);
  width: 3px;
  height: 18px;
  border-radius: 0 3px 3px 0;
  background: var(--primary);
}

.nav-icon {
  width: 22px;
  height: 22px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  background: var(--side-icon-bg);
  color: var(--side-text-dim);
  flex-shrink: 0;
}

.nav-item.router-link-active .nav-icon {
  background: var(--primary);
  color: var(--primary-on);
}

.nav-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.side-foot {
  border-top: 1px solid var(--side-border);
  padding-top: 12px;
  margin-top: 12px;
}

.tenant {
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 6px 6px 10px;
}

.tenant-text {
  min-width: 0;
}

.tenant-name {
  font-size: 12.5px;
  font-weight: 600;
  color: var(--side-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tenant-user {
  font-size: 11px;
  color: var(--side-text-faint);
}

.avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--side-avatar-text);
  background: var(--side-avatar-bg);
  border: 1px solid var(--side-avatar-border);
  flex-shrink: 0;
}

.avatar-sm {
  width: 26px;
  height: 26px;
  font-size: 11px;
  color: var(--primary-text);
  background: var(--primary-soft);
  border-color: var(--primary-soft-strong);
}

.logout {
  width: 100%;
  height: 32px;
  border-radius: 8px;
  border: 1px solid var(--side-border);
  background: transparent;
  color: var(--side-text-dim);
  font-size: 12.5px;
  transition: background 0.15s, color 0.15s;
}

.logout:hover {
  background: var(--side-hover);
  color: var(--side-text);
}

.main-area {
  min-width: 0;
  display: flex;
  flex-direction: column;
}

.topbar {
  position: sticky;
  top: 0;
  z-index: 20;
  height: 56px;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 0 28px;
  background: var(--topbar-bg);
  backdrop-filter: blur(10px);
  border-bottom: 1px solid var(--border);
}

.crumb {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.crumb-root {
  color: var(--text-muted);
}

.crumb-sep {
  color: var(--text-subtle);
}

.crumb-current {
  color: var(--text);
  font-weight: 500;
}

.env {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 24px;
  padding: 0 10px;
  border-radius: 999px;
  background: var(--surface-muted);
  color: var(--text-muted);
  font-size: 11.5px;
  border: 1px solid var(--border);
}

.env-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--success);
}

.main {
  min-width: 0;
  padding: 24px 28px 56px;
}

.page-shell {
  width: 100%;
  max-width: 1280px;
  margin: 0 auto;
}

.page-shell.wide {
  max-width: none;
}

@media (max-width: 960px) {
  .console {
    grid-template-columns: minmax(0, 1fr);
  }

  .sidebar {
    position: static;
    height: auto;
    flex-direction: row;
    align-items: center;
    gap: 10px;
    padding: 10px 12px;
    overflow-x: auto;
  }

  .brand {
    border-bottom: none;
    padding: 0;
  }

  .brand-text {
    display: none;
  }

  .nav {
    flex-direction: row;
    padding-top: 0;
    gap: 4px;
  }

  .nav-title {
    display: none;
  }

  .nav-item.router-link-active::before {
    display: none;
  }

  .side-foot {
    border-top: none;
    margin: 0 0 0 auto;
    padding-top: 0;
    display: flex;
    align-items: center;
    gap: 8px;
  }

  .tenant {
    display: none;
  }

  .logout {
    width: auto;
    padding: 0 10px;
  }

  .topbar {
    display: none;
  }

  .main {
    padding: 18px 16px 40px;
  }
}
.tenant-btn {
  width: 100%;
  border: none;
  background: transparent;
  color: inherit;
  cursor: pointer;
  border-radius: 8px;
  transition: background 0.15s;
}

.tenant-btn:hover {
  background: var(--side-hover);
}

.ws-caret {
  margin-left: auto;
  font-size: 10px;
  color: var(--side-text-faint);
}

.ws-menu {
  margin: 0 0 8px;
  border: 1px solid var(--side-border);
  border-radius: 8px;
  overflow: hidden;
  background: var(--side-hover);
}

.ws-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
  gap: 8px;
  padding: 8px 10px;
  border: none;
  background: transparent;
  color: var(--side-text-dim);
  font-size: 12.5px;
  text-align: left;
  cursor: pointer;
}

.ws-item:hover {
  background: var(--side-hover);
  color: var(--side-text);
}

.ws-item.active {
  background: var(--side-active-bg);
  color: var(--side-active-text);
}

.ws-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ws-role {
  font-size: 11px;
  color: var(--side-text-faint);
  flex-shrink: 0;
}

.icon-btn {
  width: 28px;
  height: 28px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border: 1px solid var(--border);
  border-radius: 8px;
  background: var(--surface);
  color: var(--text-muted);
  font-size: 13px;
}

.icon-btn:hover {
  color: var(--primary);
  border-color: var(--border-strong);
}
</style>
