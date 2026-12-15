import { defineStore } from 'pinia'
import { get, post, setToken } from '@/api/client'
import type { AuthView, TenantView, UserView, WorkspaceView } from '@/api/types'

interface AuthState {
  user: UserView | null
  tenant: TenantView | null
  workspaces: WorkspaceView[]
  ready: boolean
}

/**
 * 鉴权状态。登录态保存在 localStorage，刷新后由 restore() 恢复。
 */
export const useAuthStore = defineStore('auth', {
  state: (): AuthState => ({
    user: null,
    tenant: null,
    workspaces: [],
    ready: false
  }),

  getters: {
    authenticated: (state) => state.user !== null,
    displayName: (state) => state.user?.displayName || state.user?.email || '',
    tenantName: (state) => state.tenant?.name || '',
    role: (state) => state.user?.role || '',
    userId: (state) => state.user?.id || ''
  },

  actions: {
    async restore() {
      if (this.ready) {
        return
      }
      try {
        const me = await get<{ user: UserView; tenant: TenantView }>('/me')
        this.user = me.user
        this.tenant = me.tenant
      } catch {
        this.user = null
        this.tenant = null
      } finally {
        this.ready = true
      }
    },

    async login(email: string, password: string) {
      const auth = await post<AuthView>('/auth/login', { email, password })
      setToken(auth.token)
      this.user = auth.user
      this.tenant = auth.tenant
      this.ready = true
      return auth
    },

    async register(email: string, password: string, tenantName: string, inviteToken?: string) {
      const auth = await post<AuthView>('/auth/register', { email, password, tenantName, inviteToken })
      setToken(auth.token)
      this.user = auth.user
      this.tenant = auth.tenant
      this.ready = true
      return auth
    },

    /** 加载当前账号可访问的工作空间，用于控制台切换器。 */
    async loadWorkspaces() {
      try {
        this.workspaces = await get<WorkspaceView[]>('/tenant/workspaces')
      } catch {
        this.workspaces = []
      }
      return this.workspaces
    },

    /** 切换工作空间并替换本地 JWT，之后需要刷新页面数据。 */
    async switchWorkspace(tenantId: string) {
      const auth = await post<AuthView>(`/tenant/workspaces/${tenantId}/switch`)
      setToken(auth.token)
      this.user = auth.user
      this.tenant = auth.tenant
      return auth
    },

    logout() {
      setToken(null)
      this.user = null
      this.tenant = null
      this.workspaces = []
    }
  }
})
