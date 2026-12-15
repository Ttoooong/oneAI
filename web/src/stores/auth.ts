import { defineStore } from 'pinia'
import { get, post, setToken } from '@/api/client'
import { workspaceApi } from '@/api/workspace'
import type { AuthView, TenantView, UserView } from '@/api/types'

interface AuthState {
  user: UserView | null
  tenant: TenantView | null
  ready: boolean
}

/**
 * 鉴权状态。登录态保存在 localStorage，刷新后由 restore() 恢复。
 */
export const useAuthStore = defineStore('auth', {
  state: (): AuthState => ({
    user: null,
    tenant: null,
    ready: false
  }),

  getters: {
    authenticated: (state) => state.user !== null,
    displayName: (state) => state.user?.displayName || state.user?.email || '',
    tenantName: (state) => state.tenant?.name || ''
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
      this.applyAuth(auth)
      return auth
    },

    applyAuth(auth: AuthView) {
      setToken(auth.token)
      this.user = auth.user
      this.tenant = auth.tenant
      this.ready = true
    },

    /** 切换工作空间：后端用目标租户重新签发 JWT。 */
    async switchWorkspace(tenantId: string) {
      this.applyAuth(await workspaceApi.switchTenant(tenantId))
    },

    /** 接受邀请后自动进入邀请方的工作空间。 */
    async acceptInvite(token: string) {
      this.applyAuth(await workspaceApi.acceptInvite(token))
    },

    logout() {
      setToken(null)
      this.user = null
      this.tenant = null
    }
  }
})
