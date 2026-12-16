import { defineStore } from 'pinia'

export type Locale = 'zh' | 'en'
export type Theme = 'light' | 'dark'

const LOCALE_KEY = 'oneai.locale'
const THEME_KEY = 'oneai.theme'

/** 导航级国际化文案：覆盖主要入口与常用操作。 */
const dict: Record<Locale, Record<string, string>> = {
  zh: {
    dashboard: '工作台',
    apps: '应用门户',
    chat: '对话',
    workflows: '工作流平台',
    agents: 'Agent 平台',
    mcp: 'MCP Hub',
    skills: 'Skills Hub',
    plugins: '插件市场',
    knowledge: '知识库',
    team: '团队与邀请',
    settings: '设置',
    apiKeys: 'API Key 与用量',
    logout: '退出',
    platform: '平台',
    resources: '资源',
    developer: '开发者',
    workspace: '工作空间'
  },
  en: {
    dashboard: 'Dashboard',
    apps: 'Apps',    chat: 'Chat',
    workflows: 'Workflows',
    agents: 'Agents',
    mcp: 'MCP Hub',
    skills: 'Skills Hub',
    plugins: 'Plugins',
    knowledge: 'Knowledge',
    team: 'Team',
    settings: 'Settings',
    apiKeys: 'API Keys & Usage',
    logout: 'Sign out',
    platform: 'Platform',
    resources: 'Resources',
    developer: 'Developer',
    workspace: 'Workspace'
  }
}

/**
 * 界面偏好：主题与语言。写入 localStorage 并在根节点上应用主题，
 * 刷新后保持一致；SSR 阶段不访问 window。
 */
export const useUiStore = defineStore('ui', {
  state: (): { locale: Locale; theme: Theme } => ({
    locale: 'zh',
    theme: 'light'
  }),

  getters: {
    t: (state) => (key: string) => dict[state.locale][key] || key
  },

  actions: {
    init() {
      if (typeof window === 'undefined') {
        return
      }
      const locale = window.localStorage.getItem(LOCALE_KEY)
      const theme = window.localStorage.getItem(THEME_KEY)
      if (locale === 'zh' || locale === 'en') {
        this.locale = locale
      }
      if (theme === 'light' || theme === 'dark') {
        this.theme = theme
      }
      this.apply()
    },

    setLocale(locale: Locale) {
      this.locale = locale
      if (typeof window !== 'undefined') {
        window.localStorage.setItem(LOCALE_KEY, locale)
      }
    },

    toggleTheme() {
      this.theme = this.theme === 'light' ? 'dark' : 'light'
      if (typeof window !== 'undefined') {
        window.localStorage.setItem(THEME_KEY, this.theme)
      }
      this.apply()
    },

    apply() {
      if (typeof document !== 'undefined') {
        document.documentElement.dataset.theme = this.theme
      }
    }
  }
})
