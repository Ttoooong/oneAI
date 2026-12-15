import { defineStore } from 'pinia'

type Locale = 'zh' | 'en'

const dictionary: Record<Locale, Record<string, string>> = {
  zh: {
    platform: '平台',
    resources: '资源',
    developers: '开发者',
    dashboard: '工作台',
    apps: '对话应用',
    workflows: '工作流平台',
    agents: 'Agent 平台',
    mcp: 'MCP Hub',
    skills: 'Skills Hub',
    plugins: '插件中心',
    kb: '知识库',
    chat: '对话',
    logs: '对话日志',
    apiKeys: 'API Key 与用量',
    team: '团队与权限',
    theme: '主题',
    language: '语言'
  },
  en: {
    platform: 'Platform',
    resources: 'Resources',
    developers: 'Developers',
    dashboard: 'Dashboard',
    apps: 'Chat Apps',
    workflows: 'Workflows',
    agents: 'Agents',
    mcp: 'MCP Hub',
    skills: 'Skills Hub',
    plugins: 'Plugins',
    kb: 'Knowledge Base',
    chat: 'Chat',
    logs: 'Chat Logs',
    apiKeys: 'API Keys & Usage',
    team: 'Team & Roles',
    theme: 'Theme',
    language: 'Language'
  }
}

function read(key: string, fallback: string) {
  if (typeof localStorage === 'undefined') {
    return fallback
  }
  return localStorage.getItem(key) || fallback
}

/** 界面偏好：中英文与明暗主题，持久化到 localStorage 并作用到根元素。 */
export const useUiStore = defineStore('ui', {
  state: () => ({
    locale: read('oneai.locale', 'zh') as Locale,
    theme: read('oneai.theme', 'light')
  }),
  actions: {
    apply() {
      if (typeof document !== 'undefined') {
        document.documentElement.dataset.theme = this.theme
        document.documentElement.lang = this.locale === 'zh' ? 'zh-CN' : 'en'
      }
    },
    toggleTheme() {
      this.theme = this.theme === 'dark' ? 'light' : 'dark'
      if (typeof localStorage !== 'undefined') {
        localStorage.setItem('oneai.theme', this.theme)
      }
      this.apply()
    },
    toggleLocale() {
      this.locale = this.locale === 'zh' ? 'en' : 'zh'
      if (typeof localStorage !== 'undefined') {
        localStorage.setItem('oneai.locale', this.locale)
      }
      this.apply()
    },
    t(key: string) {
      return dictionary[this.locale][key] || dictionary.zh[key] || key
    }
  }
})
