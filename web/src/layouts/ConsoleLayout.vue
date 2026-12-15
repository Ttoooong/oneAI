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
        <div v-for="group in groups" :key="group.titleKey" class="nav-group">
          <div class="nav-title">{{ ui.t(group.titleKey) }}</div>
          <RouterLink v-for="item in group.items" :key="item.to" :to="item.to" class="nav-item">
            <span class="nav-icon">{{ item.icon }}</span>
            <span class="nav-label">{{ ui.t(item.labelKey) }}</span>
            <span v-if="item.badge" class="nav-badge">{{ item.badge }}</span>
          </RouterLink>
        </div>
      </nav>

      <div class="side-foot">
        <div class="tenant-wrap">
          <button class="tenant" type="button" @click="workspaceOpen = !workspaceOpen">
            <span class="avatar">{{ initial }}</span>
            <div class="tenant-text">
              <div class="tenant-name">{{ auth.tenantName || '工作空间' }}</div>
              <div class="tenant-user">{{ auth.displayName || '未登录' }}</div>
            </div>
            <span class="switch-caret">⌄</span>
          </button>
          <div v-if="workspaceOpen" class="workspace-menu">
            <button
              v-for="workspace in auth.workspaces"
              :key="workspace.tenantId"
              :class="['workspace-item', { active: workspace.tenantId === auth.tenant?.id }]"
              type="button"
              @click="switchWorkspace(workspace.tenantId)"
            >
              <span class="ws-name">{{ workspace.name }}</span>
              <span class="ws-role">{{ roleLabel(workspace.role) }}</span>
            </button>
            <div v-if="!auth.workspaces.length" class="menu-empty">当前只有这一个工作空间</div>
            <RouterLink to="/team" class="workspace-item invite-entry" @click="workspaceOpen = false">
              <span class="ws-name">邀请成员 / 新建链接</span>
            </RouterLink>
          </div>
        </div>
        <button class="logout" @click="logout">退出</button>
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
        <button class="pref-btn" type="button" :title="ui.t('language')" @click="ui.toggleLocale()">
          {{ ui.locale === 'zh' ? '中 / EN' : 'EN / 中' }}
        </button>
        <button class="pref-btn" type="button" :title="ui.t('theme')" @click="ui.toggleTheme()">
          {{ ui.theme === 'dark' ? '☀' : '☾' }}
        </button>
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
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'

const auth = useAuthStore()
const ui = useUiStore()
const route = useRoute()
const router = useRouter()
const workspaceOpen = ref(false)

interface NavItem {
  to: string
  labelKey: string
  icon: string
  badge?: string
}

const groups: { titleKey: string; items: NavItem[] }[] = [
  {
    titleKey: 'platform',
    items: [
      { to: '/dashboard', labelKey: 'dashboard', icon: '台' },
      { to: '/apps', labelKey: 'apps', icon: '应' },
      { to: '/workflows', labelKey: 'workflows', icon: '流' },
      { to: '/agents', labelKey: 'agents', icon: 'A' },
      { to: '/mcp', labelKey: 'mcp', icon: 'M' },
      { to: '/skills', labelKey: 'skills', icon: 'S' },
      { to: '/plugins', labelKey: 'plugins', icon: '插' }
    ]
  },
  {
    titleKey: 'resources',
    items: [
      { to: '/knowledge-bases', labelKey: 'kb', icon: '知' },
      { to: '/chat', labelKey: 'chat', icon: '对' },
      { to: '/logs', labelKey: 'logs', icon: '志' }
    ]
  },
  {
    titleKey: 'developers',
    items: [
      { to: '/api-keys', labelKey: 'apiKeys', icon: 'K' },
      { to: '/team', labelKey: 'team', icon: '队' }
    ]
  }
]

const pageTitle = computed(() => String(route.meta.title || '工作台'))
const initial = computed(() => (auth.displayName || 'U').slice(0, 1).toUpperCase())

onMounted(async () => {
  ui.apply()
  await auth.restore()
  if (!auth.authenticated) {
    router.replace({ name: 'login' })
    return
  }
  await auth.loadWorkspaces()
})

async function switchWorkspace(tenantId: string) {
  if (tenantId === auth.tenant?.id) {
    workspaceOpen.value = false
    return
  }
  try {
    await auth.switchWorkspace(tenantId)
    workspaceOpen.value = false
    // 切换租户后所有列表数据都需要重新拉取，整页刷新最可靠。
    window.location.reload()
  } catch {
    workspaceOpen.value = false
  }
}

function roleLabel(role: string) {
  return role === 'OWNER' ? '所有者' : role === 'ADMIN' ? '管理员' : '成员'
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
  background: linear-gradient(180deg, #0b1220 0%, #0f1a2e 55%, #101f38 100%);
  color: #e2e8f4;
  overflow-y: auto;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 0 6px 18px;
  border-bottom: 1px solid rgba(255, 255, 255, 0.08);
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
  color: #fff;
  background: linear-gradient(135deg, #3b82f6 0%, #6366f1 100%);
  box-shadow: 0 6px 16px rgba(59, 130, 246, 0.35);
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
  color: rgba(226, 232, 244, 0.45);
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
  color: rgba(226, 232, 244, 0.35);
}

.nav-item {
  position: relative;
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 10px;
  border-radius: 8px;
  color: rgba(226, 232, 244, 0.78);
  font-size: 13.5px;
  transition: background 0.15s, color 0.15s;
}

.nav-item:hover {
  background: rgba(255, 255, 255, 0.06);
  color: #fff;
}

.nav-item.router-link-active {
  background: rgba(59, 130, 246, 0.18);
  color: #fff;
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
  background: #3b82f6;
}

.nav-icon {
  width: 22px;
  height: 22px;
  border-radius: 6px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  background: rgba(255, 255, 255, 0.08);
  color: rgba(226, 232, 244, 0.72);
  flex-shrink: 0;
}

.nav-item.router-link-active .nav-icon {
  background: linear-gradient(135deg, #3b82f6, #6366f1);
  color: #fff;
}

.nav-label {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.side-foot {
  border-top: 1px solid rgba(255, 255, 255, 0.08);
  padding-top: 12px;
  margin-top: 12px;
}

.tenant-wrap {
  position: relative;
}

.tenant {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 9px;
  padding: 6px 6px 10px;
  border: none;
  background: transparent;
  color: inherit;
  text-align: left;
  cursor: pointer;
}

.switch-caret {
  margin-left: auto;
  color: rgba(226, 232, 244, 0.5);
  font-size: 13px;
}

.workspace-menu {
  position: absolute;
  left: 0;
  right: 0;
  bottom: calc(100% + 6px);
  padding: 6px;
  border-radius: 10px;
  background: #16233a;
  border: 1px solid rgba(255, 255, 255, 0.1);
  box-shadow: 0 12px 30px rgba(0, 0, 0, 0.35);
  display: flex;
  flex-direction: column;
  gap: 2px;
  z-index: 30;
}

.workspace-item {
  width: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 7px 9px;
  border: none;
  border-radius: 7px;
  background: transparent;
  color: rgba(226, 232, 244, 0.8);
  font-size: 12.5px;
  text-align: left;
  cursor: pointer;
}

.workspace-item:hover {
  background: rgba(255, 255, 255, 0.08);
  color: #fff;
}

.workspace-item.active {
  background: rgba(59, 130, 246, 0.2);
  color: #fff;
}

.ws-name {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.ws-role {
  font-size: 11px;
  color: rgba(226, 232, 244, 0.45);
  flex-shrink: 0;
}

.invite-entry {
  border-top: 1px solid rgba(255, 255, 255, 0.08);
  margin-top: 4px;
  padding-top: 8px;
  border-radius: 0 0 7px 7px;
}

.menu-empty {
  padding: 8px 9px;
  font-size: 12px;
  color: rgba(226, 232, 244, 0.45);
}

.tenant-text {
  min-width: 0;
}

.tenant-name {
  font-size: 12.5px;
  font-weight: 600;
  color: #f1f5ff;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.tenant-user {
  font-size: 11px;
  color: rgba(226, 232, 244, 0.45);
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
  color: #dbeafe;
  background: rgba(59, 130, 246, 0.22);
  border: 1px solid rgba(147, 197, 253, 0.25);
  flex-shrink: 0;
}

.avatar-sm {
  width: 26px;
  height: 26px;
  font-size: 11px;
  color: #1d4ed8;
  background: #e8f0ff;
  border-color: #c7dbfe;
}

.logout {
  width: 100%;
  height: 32px;
  border-radius: 8px;
  border: 1px solid rgba(255, 255, 255, 0.14);
  background: transparent;
  color: rgba(226, 232, 244, 0.72);
  font-size: 12.5px;
  transition: background 0.15s, color 0.15s;
}

.logout:hover {
  background: rgba(255, 255, 255, 0.08);
  color: #fff;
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
  background: rgba(255, 255, 255, 0.82);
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
  color: #cbd5e1;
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
  background: #f1f5fb;
  color: #475569;
  font-size: 11.5px;
  border: 1px solid #e2e8f0;
}

.env-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #22c55e;
}

.pref-btn {
  height: 28px;
  padding: 0 10px;
  border-radius: 999px;
  border: 1px solid var(--border);
  background: var(--surface);
  color: var(--text-muted);
  font-size: 12px;
}

.pref-btn:hover {
  color: var(--text);
  border-color: #c9d1da;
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

  .main {
    padding: 16px 14px 40px;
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
</style>
