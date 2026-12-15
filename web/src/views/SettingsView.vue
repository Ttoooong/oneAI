<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">设置</h1>
        <p class="page-sub">配额、主题与语言。配额超限时请求会返回 429，避免费用失控。</p>
      </div>
      <div class="page-actions">
        <button class="btn" :disabled="loading" @click="load">刷新</button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="notice" class="alert alert-success">{{ notice }}</div>

    <div class="section-title">本月配额</div>
    <div class="card card-pad">
      <div v-if="loading" class="empty"><span class="spinner"></span> 加载中...</div>
      <template v-else-if="quota">
        <div class="quota-row">
          <div class="row">
            <strong>Token</strong>
            <span class="space" />
            <span class="muted">{{ quota.usedTokens }} / {{ quota.monthlyTokens }}</span>
          </div>
          <div class="bar"><span :style="{ width: percent(quota.usedTokens, quota.monthlyTokens) }"></span></div>
        </div>
        <div class="quota-row">
          <div class="row">
            <strong>请求数</strong>
            <span class="space" />
            <span class="muted">{{ quota.usedRequests }} / {{ quota.monthlyRequests }}</span>
          </div>
          <div class="bar"><span :style="{ width: percent(quota.usedRequests, quota.monthlyRequests) }"></span></div>
        </div>
        <div class="quota-row">
          <div class="row">
            <strong>每分钟请求</strong>
            <span class="space" />
            <span class="muted">{{ quota.usedRpm }} / {{ quota.rpm }}</span>
          </div>
          <div class="bar"><span :style="{ width: percent(quota.usedRpm, quota.rpm) }"></span></div>
        </div>

        <div v-if="isAdmin" class="admin-quota">
          <div class="form-grid">
            <div class="field">
              <label for="quota-tokens">月 Token 上限</label>
              <input id="quota-tokens" v-model.number="form.monthlyTokens" class="input" type="number" min="1000" />
            </div>
            <div class="field">
              <label for="quota-requests">月请求上限</label>
              <input id="quota-requests" v-model.number="form.monthlyRequests" class="input" type="number" min="1" />
            </div>
            <div class="field">
              <label for="quota-rpm">每分钟请求上限</label>
              <input id="quota-rpm" v-model.number="form.rpm" class="input" type="number" min="1" />
            </div>
          </div>
          <button class="btn btn-primary" :disabled="saving" @click="saveQuota">
            <span v-if="saving" class="spinner"></span>
            保存配额
          </button>
        </div>
        <p v-else class="muted">只有工作空间所有者或管理员可以调整配额。</p>
      </template>
      <div v-else class="empty">暂无配额数据</div>
    </div>

    <div class="section-title">外观与语言</div>
    <div class="card card-pad">
      <div class="row row-wrap settings-row">
        <div>
          <div class="setting-name">主题</div>
          <div class="muted small">深色主题适合长时间值守与演示</div>
        </div>
        <span class="space" />
        <button class="btn" @click="ui.toggleTheme()">
          {{ ui.theme === 'light' ? '切换到深色' : '切换到浅色' }}
        </button>
      </div>
      <div class="row row-wrap settings-row">
        <div>
          <div class="setting-name">界面语言</div>
          <div class="muted small">覆盖导航与主要入口文案</div>
        </div>
        <span class="space" />
        <select class="select lang" :value="ui.locale" @change="changeLocale">
          <option value="zh">简体中文</option>
          <option value="en">English</option>
        </select>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ApiRequestError } from '@/api/client'
import { workspaceApi } from '@/api/workspace'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import type { Quota } from '@/api/types'

const auth = useAuthStore()
const ui = useUiStore()

const quota = ref<Quota | null>(null)
const loading = ref(false)
const saving = ref(false)
const error = ref('')
const notice = ref('')
const form = reactive({ monthlyTokens: 0, monthlyRequests: 0, rpm: 0 })

const isAdmin = computed(() => auth.user?.role === 'OWNER' || auth.user?.role === 'ADMIN')

onMounted(load)

async function load() {
  loading.value = true
  error.value = ''
  try {
    quota.value = await workspaceApi.quota()
    form.monthlyTokens = quota.value.monthlyTokens
    form.monthlyRequests = quota.value.monthlyRequests
    form.rpm = quota.value.rpm
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载配额失败'
  } finally {
    loading.value = false
  }
}

async function saveQuota() {
  saving.value = true
  error.value = ''
  notice.value = ''
  try {
    quota.value = await workspaceApi.updateQuota({
      monthlyTokens: form.monthlyTokens,
      monthlyRequests: form.monthlyRequests,
      rpm: form.rpm
    })
    notice.value = '配额已更新'
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '保存失败'
  } finally {
    saving.value = false
  }
}

function changeLocale(event: Event) {
  const value = (event.target as HTMLSelectElement).value
  ui.setLocale(value === 'en' ? 'en' : 'zh')
}

function percent(used: number, total: number) {
  if (!total) {
    return '0%'
  }
  return `${Math.min(100, Math.round((used / total) * 100))}%`
}
</script>

<style scoped>
.quota-row {
  margin-bottom: 16px;
}

.quota-row strong {
  font-size: 13px;
  font-weight: 600;
}

.bar {
  height: 8px;
  border-radius: 999px;
  background: #eef1f5;
  margin-top: 8px;
  overflow: hidden;
}

:root[data-theme='dark'] .bar {
  background: #1b2740;
}

.bar span {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: linear-gradient(90deg, #2563eb, #6366f1);
}

.admin-quota {
  margin-top: 20px;
  padding-top: 16px;
  border-top: 1px solid var(--border);
}

.settings-row {
  padding: 12px 0;
  border-bottom: 1px solid var(--border);
}

.settings-row:last-child {
  border-bottom: none;
}

.setting-name {
  font-weight: 600;
  font-size: 13.5px;
}

.small {
  font-size: 12px;
}

.lang {
  width: 160px;
}
</style>
