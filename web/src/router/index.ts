import { createMemoryHistory, createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { getToken } from '@/api/client'

const routes: RouteRecordRaw[] = [
  // 根路径必须用独立的重定向记录：若依赖布局下的空子路由，
  // 会先命中第一个 path 为 '/' 的记录导致只渲染布局外壳。
  { path: '/', redirect: '/dashboard' },
  {
    path: '/',
    component: () => import('@/layouts/AuthLayout.vue'),
    children: [
      {
        path: 'login',
        name: 'login',
        component: () => import('@/views/LoginView.vue'),
        meta: { public: true, title: '登录' }
      },
      {
        path: 'register',
        name: 'register',
        component: () => import('@/views/RegisterView.vue'),
        meta: { public: true, title: '注册' }
      },
      {
        path: 'forgot-password',
        name: 'forgot-password',
        component: () => import('@/views/AuthActionView.vue'),
        meta: { public: true, title: '找回密码', mode: 'forgot' }
      },
      {
        path: 'reset-password',
        name: 'reset-password',
        component: () => import('@/views/AuthActionView.vue'),
        meta: { public: true, title: '重置密码', mode: 'reset' }
      },
      {
        path: 'verify-email',
        name: 'verify-email',
        component: () => import('@/views/AuthActionView.vue'),
        meta: { public: true, title: '邮箱验证', mode: 'verify' }
      },
      {
        path: 'oauth/callback',
        name: 'oauth-callback',
        component: () => import('@/views/OAuthCallbackView.vue'),
        meta: { public: true, title: '第三方登录' }
      }
    ]
  },
  {
    path: '/',
    component: () => import('@/layouts/ConsoleLayout.vue'),
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/DashboardView.vue'),
        meta: { title: '工作台' }
      },
      {
        path: 'knowledge-bases',
        name: 'knowledge-bases',
        component: () => import('@/views/KnowledgeBaseView.vue'),
        meta: { title: '知识库' }
      },
      {
        path: 'knowledge-bases/:kbId',
        name: 'knowledge-base-detail',
        component: () => import('@/views/KnowledgeBaseDetailView.vue'),
        meta: { title: '知识库详情' }
      },
      {
        path: 'workflows',
        name: 'workflows',
        component: () => import('@/views/WorkflowListView.vue'),
        meta: { title: '工作流' }
      },
      {
        path: 'workflows/:appId',
        name: 'workflow-editor',
        component: () => import('@/views/WorkflowEditorView.vue'),
        meta: { title: '工作流编排', wide: true }
      },
      {
        path: 'agents',
        name: 'agents',
        component: () => import('@/views/AgentListView.vue'),
        meta: { title: 'Agent' }
      },
      {
        path: 'agents/:appId',
        name: 'agent-editor',
        component: () => import('@/views/AgentEditorView.vue'),
        meta: { title: 'Agent 配置' }
      },
      {
        path: 'mcp',
        name: 'mcp',
        component: () => import('@/views/McpHubView.vue'),
        meta: { title: 'MCP Hub' }
      },
      {
        path: 'skills',
        name: 'skills',
        component: () => import('@/views/SkillHubView.vue'),
        meta: { title: 'Skills Hub' }
      },
      {
        path: 'chat',
        name: 'chat',
        component: () => import('@/views/ChatView.vue'),
        meta: { title: '对话', wide: true }
      },
      {
        path: 'chat/:sessionId',
        name: 'chat-session',
        component: () => import('@/views/ChatView.vue'),
        meta: { title: '对话', wide: true }
      },
      {
        path: 'api-keys',
        name: 'api-keys',
        component: () => import('@/views/ApiKeyView.vue'),
        meta: { title: 'API Key 与用量' }
      },
      {
        path: 'apps',
        name: 'apps',
        component: () => import('@/views/PortalView.vue'),
        meta: { title: '应用门户' }
      },
      {
        path: 'apps/:appId',
        name: 'app-chat',
        component: () => import('@/views/AppChatView.vue'),
        meta: { title: '应用对话', wide: true }
      },
      {
        path: 'ontology',
        name: 'ontology',
        component: () => import('@/views/OntologyView.vue'),
        meta: { title: '知识图谱本体', wide: true }
      },
      {
        path: 'plugins',
        name: 'plugins',
        component: () => import('@/views/PluginHubView.vue'),
        meta: { title: '插件市场' }
      },
      {
        path: 'team',
        name: 'team',
        component: () => import('@/views/TeamView.vue'),
        meta: { title: '团队与邀请' }
      },
      {
        path: 'settings',
        name: 'settings',
        component: () => import('@/views/SettingsView.vue'),
        meta: { title: '设置' }
      },
      {
        path: 'models',
        name: 'models',
        component: () => import('@/views/ModelCatalogView.vue'),
        meta: { title: '模型路由' }
      },
      {
        path: 'audit',
        name: 'audit',
        component: () => import('@/views/AuditView.vue'),
        meta: { title: '审计日志' }
      }
    ]
  },
  {
    path: '/invite/:token',
    name: 'invite',
    component: () => import('@/views/InviteView.vue'),
    meta: { public: true, title: '接受邀请' }
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/NotFoundView.vue'),
    meta: { public: true, title: '页面不存在' }
  }
]

export function createAppRouter() {
  // 服务端渲染没有 window，必须用内存历史；客户端用浏览器历史以支持刷新与前进后退。
  const history = typeof window === 'undefined' ? createMemoryHistory() : createWebHistory()
  return createRouter({
    history,
    routes,
    scrollBehavior: () => ({ top: 0 })
  })
}

/** 未登录访问受保护页面时跳转到登录页。 */
export function setupRouterGuards(router: ReturnType<typeof createAppRouter>) {
  router.beforeEach((to, from) => {
    if (to.meta.public) {
      return true
    }
    if (!getToken()) {
      // 首次导航必须放行：SSR 阶段没有 localStorage，若在这里跳转，
      // 服务端渲染的是登录页、客户端解析的是控制台，两边结构不一致会导致水合失败、
      // DOM 错乱（表现为布局塌陷）。改由页面挂载后再跳转。
      if (!from.name) {
        return true
      }
      return { name: 'login', query: { redirect: to.fullPath } }
    }
    return true
  })
}
