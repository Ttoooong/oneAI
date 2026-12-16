<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">插件市场</h1>
        <p class="page-sub">把外部 HTTP 接口包装成插件，工作流与 Agent 都可以直接复用；也支持导入 OpenAPI 文档批量生成。</p>
      </div>
      <div class="page-actions">
        <button class="btn" :disabled="loading" @click="load">刷新</button>
        <button class="btn" @click="openImport">导入 OpenAPI</button>
        <button class="btn btn-primary" @click="openCreate">新建插件</button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="notice" class="alert alert-success">{{ notice }}</div>
    <div v-if="loading" class="card empty"><span class="spinner"></span> 加载中...</div>
    <div v-else-if="!plugins.length" class="card empty">
      还没有插件。可以直接新建 HTTP 插件，或粘贴 OpenAPI / Swagger 文档一次性导入。
    </div>

    <div v-else class="grid-cards">
      <article v-for="plugin in plugins" :key="plugin.id" class="card card-pad plugin-card">
        <div class="row">
          <span class="method" :class="plugin.method.toLowerCase()">{{ plugin.method }}</span>
          <div class="plugin-name">{{ plugin.name }}</div>
          <span class="space" />
          <span :class="['tag', plugin.enabled ? 'tag-ready' : 'tag-failed']">
            {{ plugin.enabled ? '启用' : '停用' }}
          </span>
        </div>
        <div class="mono url">{{ plugin.url }}</div>
        <p class="plugin-desc">{{ plugin.description || '未填写描述' }}</p>
        <div v-if="plugin.params.length" class="param-row">
          <span v-for="param in plugin.params" :key="param.name" class="tag">
            {{ param.name }}{{ param.required ? '*' : '' }}
          </span>
        </div>
        <div class="row plugin-foot">
          <button class="btn btn-sm" @click="copyId(plugin)">复制 ID</button>
          <button class="btn btn-sm" @click="openInvoke(plugin)">调试</button>
          <button class="btn btn-sm" @click="toggle(plugin)">
            {{ plugin.enabled ? '停用' : '启用' }}
          </button>
          <span class="space" />
          <button class="btn btn-sm btn-danger" @click="remove(plugin)">删除</button>
        </div>
      </article>
    </div>

    <div v-if="showForm" class="modal-mask" @click.self="showForm = false">
      <div class="modal">
        <h3>新建 HTTP 插件</h3>
        <div v-if="formError" class="alert alert-error">{{ formError }}</div>
        <div class="form-grid">
          <div class="field">
            <label for="plugin-name">名称</label>
            <input id="plugin-name" v-model="form.name" class="input" placeholder="例如：天气查询" />
          </div>
          <div class="field">
            <label for="plugin-method">方法</label>
            <select id="plugin-method" v-model="form.method" class="select">
              <option>GET</option>
              <option>POST</option>
              <option>PUT</option>
              <option>PATCH</option>
              <option>DELETE</option>
            </select>
          </div>
        </div>
        <div class="field">
          <label for="plugin-url">URL（支持 {{ paramSyntax }} 占位）</label>
          <input id="plugin-url" v-model="form.url" class="input" placeholder="https://api.example.com/weather?city={{city}}" />
        </div>
        <div class="field">
          <label for="plugin-desc">描述</label>
          <input id="plugin-desc" v-model="form.description" class="input" />
        </div>
        <div class="field">
          <label for="plugin-headers">请求头（JSON）</label>
          <textarea id="plugin-headers" v-model="form.headers" class="textarea" rows="2" placeholder='{"X-Api-Key":"..."}'></textarea>
        </div>
        <div class="field">
          <label for="plugin-body">请求体模板（支持 {{ paramSyntax }} 占位，GET 可留空）</label>
          <textarea id="plugin-body" v-model="form.body" class="textarea" rows="3" placeholder='{"city":"{{city}}"}'></textarea>
        </div>
        <div class="field">
          <label for="plugin-params">参数声明（JSON 数组）</label>
          <textarea
            id="plugin-params"
            v-model="form.params"
            class="textarea"
            rows="3"
            placeholder='[{"name":"city","type":"string","description":"城市","required":true}]'
          ></textarea>
        </div>
        <div class="row">
          <span class="space" />
          <button class="btn" @click="showForm = false">取消</button>
          <button class="btn btn-primary" :disabled="saving" @click="save">
            <span v-if="saving" class="spinner"></span>
            保存
          </button>
        </div>
      </div>
    </div>

    <div v-if="showImport" class="modal-mask" @click.self="showImport = false">
      <div class="modal">
        <h3>导入 OpenAPI / Swagger</h3>
        <div v-if="formError" class="alert alert-error">{{ formError }}</div>
        <p class="muted">粘贴 OpenAPI 3 或 Swagger 2 文档（YAML 或 JSON），每个接口会生成一个插件。</p>
        <textarea v-model="importSpec" class="textarea code" rows="12" placeholder="openapi: 3.0.0&#10;info: ..."></textarea>
        <div class="row mt-16">
          <span class="space" />
          <button class="btn" @click="showImport = false">取消</button>
          <button class="btn btn-primary" :disabled="importing" @click="runImport">
            <span v-if="importing" class="spinner"></span>
            导入
          </button>
        </div>
      </div>
    </div>

    <div v-if="invoking" class="modal-mask" @click.self="invoking = null">
      <div class="modal">
        <h3>调试：{{ invoking.name }}</h3>
        <div class="field">
          <label for="plugin-args">参数（JSON）</label>
          <textarea id="plugin-args" v-model="invokeArgs" class="textarea code" rows="5"></textarea>
        </div>
        <div class="row">
          <button class="btn btn-primary" :disabled="invokingBusy" @click="runInvoke">
            <span v-if="invokingBusy" class="spinner"></span>
            执行
          </button>
          <span class="space" />
          <button class="btn" @click="invoking = null">关闭</button>
        </div>
        <div v-if="invokeResult" class="mt-16">
          <div class="row">
            <span class="tag" :class="invokeResult.status < 400 ? 'tag-ready' : 'tag-failed'">
              HTTP {{ invokeResult.status }}
            </span>
          </div>
          <pre class="code-block mt-16">{{ invokeResult.output }}</pre>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ApiRequestError } from '@/api/client'
import { pluginApi } from '@/api/apps'
import type { Plugin } from '@/api/types'

const plugins = ref<Plugin[]>([])
const paramSyntax = '{{参数}}'
const loading = ref(false)
const error = ref('')
const notice = ref('')

const showForm = ref(false)
const saving = ref(false)
const formError = ref('')
const form = reactive({ name: '', description: '', method: 'GET', url: '', headers: '', body: '', params: '' })

const showImport = ref(false)
const importing = ref(false)
const importSpec = ref('')

const invoking = ref<Plugin | null>(null)
const invokeArgs = ref('{}')
const invokingBusy = ref(false)
const invokeResult = ref<{ output: string; status: number } | null>(null)

onMounted(load)

async function load() {
  loading.value = true
  error.value = ''
  try {
    plugins.value = await pluginApi.list()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载插件失败'
  } finally {
    loading.value = false
  }
}

function openCreate() {
  form.name = ''
  form.description = ''
  form.method = 'GET'
  form.url = ''
  form.headers = ''
  form.body = ''
  form.params = ''
  formError.value = ''
  showForm.value = true
}

async function save() {
  formError.value = ''
  if (!form.name.trim() || !form.url.trim()) {
    formError.value = '名称与 URL 必须填写'
    return
  }
  let headers: Record<string, string> = {}
  let params: { name: string; type: string; description: string; required: boolean }[] = []
  try {
    headers = form.headers.trim() ? JSON.parse(form.headers) : {}
  } catch {
    formError.value = '请求头不是合法 JSON'
    return
  }
  try {
    params = form.params.trim() ? JSON.parse(form.params) : []
  } catch {
    formError.value = '参数声明不是合法 JSON'
    return
  }
  saving.value = true
  try {
    await pluginApi.create({
      name: form.name.trim(),
      description: form.description.trim() || undefined,
      method: form.method,
      url: form.url.trim(),
      headers,
      bodyTemplate: form.body,
      params,
      enabled: true
    })
    showForm.value = false
    notice.value = '插件已创建，可以在工作流或 Agent 中引用插件 ID'
    await load()
  } catch (ex) {
    formError.value = ex instanceof ApiRequestError ? ex.message : '创建失败'
  } finally {
    saving.value = false
  }
}

function openImport() {
  importSpec.value = ''
  formError.value = ''
  showImport.value = true
}

async function runImport() {
  formError.value = ''
  if (!importSpec.value.trim()) {
    formError.value = '请粘贴 OpenAPI 文档'
    return
  }
  importing.value = true
  try {
    const result = await pluginApi.importOpenApi(importSpec.value)
    showImport.value = false
    notice.value = `已导入 ${result.imported} 个插件`
    await load()
  } catch (ex) {
    formError.value = ex instanceof ApiRequestError ? ex.message : '导入失败'
  } finally {
    importing.value = false
  }
}

function openInvoke(plugin: Plugin) {
  invoking.value = plugin
  invokeResult.value = null
  const args: Record<string, string> = {}
  plugin.params.forEach((param) => {
    args[param.name] = ''
  })
  invokeArgs.value = JSON.stringify(args, null, 2)
}

async function runInvoke() {
  if (!invoking.value) {
    return
  }
  let args: Record<string, unknown> = {}
  try {
    args = invokeArgs.value.trim() ? JSON.parse(invokeArgs.value) : {}
  } catch {
    error.value = '参数不是合法 JSON'
    return
  }
  invokingBusy.value = true
  error.value = ''
  try {
    invokeResult.value = await pluginApi.invoke(invoking.value.id, args)
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '调用失败'
  } finally {
    invokingBusy.value = false
  }
}

async function toggle(plugin: Plugin) {
  try {
    await pluginApi.update(plugin.id, { enabled: !plugin.enabled })
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '更新失败'
  }
}

async function remove(plugin: Plugin) {
  if (typeof window !== 'undefined' && !window.confirm(`确认删除插件「${plugin.name}」？`)) {
    return
  }
  try {
    await pluginApi.remove(plugin.id)
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '删除失败'
  }
}

async function copyId(plugin: Plugin) {
  notice.value = ''
  try {
    await navigator.clipboard.writeText(plugin.id)
    notice.value = `已复制插件 ID：${plugin.id}`
  } catch {
    notice.value = `插件 ID：${plugin.id}`
  }
}
</script>

<style scoped>
.plugin-card {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.method {
  padding: 2px 8px;
  border-radius: 6px;
  font-size: 11px;
  font-weight: 700;
  background: var(--info-soft);
  color: var(--info-text);
}

.method.post {
  background: var(--success-soft);
  color: var(--success-text);
}

.method.delete {
  background: var(--danger-soft);
  color: var(--danger-text);
}

.plugin-name {
  font-weight: 600;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.url {
  color: var(--text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.plugin-desc {
  margin: 0;
  min-height: 36px;
  font-size: 12.5px;
  color: var(--text-muted);
  line-height: 1.5;
}

.param-row {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.plugin-foot {
  margin-top: auto;
  flex-wrap: wrap;
}

.code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}
</style>
