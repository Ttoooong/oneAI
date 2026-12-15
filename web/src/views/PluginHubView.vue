<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">插件中心</h1>
        <p class="page-sub">把外部 HTTP 接口登记为插件，工作流与 Agent 都能复用；也支持粘贴 OpenAPI 文档批量导入。</p>
      </div>
      <button class="btn btn-primary" @click="createOpen = !createOpen">+ 新建插件</button>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="notice" class="alert alert-success">{{ notice }}</div>

    <div v-if="createOpen" class="card card-pad create-panel">
      <div class="row row-wrap">
        <div class="field">
          <label>名称</label>
          <input v-model="form.name" class="input" placeholder="例如：天气查询" />
        </div>
        <div class="field">
          <label>方法</label>
          <select v-model="form.method" class="select">
            <option>GET</option>
            <option>POST</option>
            <option>PUT</option>
            <option>DELETE</option>
          </select>
        </div>
        <div class="field grow">
          <label>URL（支持 {参数} 占位符）</label>
          <input v-model="form.url" class="input" placeholder="https://api.example.com/weather?city={city}" />
        </div>
      </div>
      <div class="field">
        <label>描述</label>
        <input v-model="form.description" class="input" placeholder="插件用途（会出现在 Agent 的提示词中）" />
      </div>
      <div class="field">
        <label>请求头 JSON（可选）</label>
        <textarea v-model="form.headers" class="textarea" rows="2" placeholder='{"Authorization":"Bearer {{token}}"}' />
      </div>
      <button class="btn btn-primary" :disabled="creating || !form.name.trim() || !form.url.trim()" @click="createPlugin">
        {{ creating ? '创建中…' : '创建插件' }}
      </button>
    </div>

    <div class="card card-pad import-panel">
      <div class="row">
        <h2 class="section-title">导入 OpenAPI</h2>
        <span class="space" />
        <button class="btn btn-sm" :disabled="importing || !spec.trim()" @click="importSpec">
          {{ importing ? '导入中…' : '导入' }}
        </button>
      </div>
      <textarea
        v-model="spec"
        class="textarea mt-16"
        rows="6"
        placeholder="粘贴 OpenAPI 3.x 的 JSON 或 YAML，支持 servers[0].url + paths 自动生成插件"
      />
    </div>

    <div v-if="loading" class="empty">加载中…</div>
    <div v-else-if="!plugins.length" class="card empty">还没有插件，点击右上角新建或导入 OpenAPI。</div>

    <div v-else class="card table-scroll">
      <table>
        <thead>
          <tr>
            <th>插件</th>
            <th style="width: 80px">方法</th>
            <th>地址</th>
            <th style="width: 90px">来源</th>
            <th style="width: 200px">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="plugin in plugins" :key="plugin.id">
            <td>
              <div class="plugin-name">{{ plugin.name }}</div>
              <div class="muted">{{ plugin.description || '未填写描述' }}</div>
            </td>
            <td><span class="tag">{{ plugin.method }}</span></td>
            <td class="mono url-cell">{{ plugin.url }}</td>
            <td><span class="tag" :class="plugin.type === 'OPENAPI' ? 'tag-flow' : 'tag-ok'">{{ plugin.type }}</span></td>
            <td class="row">
              <button class="btn btn-sm" @click="openInvoke(plugin)">测试</button>
              <button class="btn btn-sm btn-danger" @click="remove(plugin)">删除</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <div v-if="invoking" class="card card-pad mt-16">
      <div class="row">
        <div class="panel-title">测试 {{ invoking.name }}</div>
        <span class="space" />
        <button class="btn btn-sm" @click="invoking = null">关闭</button>
      </div>
      <textarea v-model="invokeArgs" class="textarea mt-16" rows="3" placeholder='参数 JSON，例如 {"city":"上海"}' />
      <button class="btn btn-primary mt-16" :disabled="calling" @click="callPlugin">
        {{ calling ? '调用中…' : '调用' }}
      </button>
      <pre v-if="invokeResult" class="code-block mt-16">{{ invokeResult }}</pre>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ApiRequestError } from '@/api/client'
import { studioApi } from '@/api/studio'
import type { Plugin } from '@/api/types'

const plugins = ref<Plugin[]>([])
const loading = ref(true)
const creating = ref(false)
const createOpen = ref(false)
const importing = ref(false)
const spec = ref('')
const error = ref('')
const notice = ref('')

const form = reactive({ name: '', description: '', method: 'GET', url: '', headers: '' })

const invoking = ref<Plugin | null>(null)
const invokeArgs = ref('{}')
const invokeResult = ref('')
const calling = ref(false)

onMounted(load)

async function load() {
  loading.value = true
  try {
    plugins.value = await studioApi.plugins()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '加载插件失败'
  } finally {
    loading.value = false
  }
}

async function createPlugin() {
  creating.value = true
  error.value = ''
  notice.value = ''
  try {
    let headers: Record<string, string> | undefined
    if (form.headers.trim()) {
      headers = JSON.parse(form.headers)
    }
    const created = await studioApi.createPlugin({
      name: form.name.trim(),
      description: form.description.trim() || undefined,
      method: form.method,
      url: form.url.trim(),
      headers
    })
    plugins.value = [created, ...plugins.value]
    form.name = ''
    form.description = ''
    form.url = ''
    form.headers = ''
    createOpen.value = false
    notice.value = '插件已创建'
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '创建失败（请求头需为合法 JSON）'
  } finally {
    creating.value = false
  }
}

async function importSpec() {
  importing.value = true
  error.value = ''
  notice.value = ''
  try {
    const result = await studioApi.importOpenApi(spec.value)
    notice.value = `已导入 ${result.imported} 个接口`
    spec.value = ''
    await load()
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '导入失败'
  } finally {
    importing.value = false
  }
}

function openInvoke(plugin: Plugin) {
  invoking.value = plugin
  invokeArgs.value = '{}'
  invokeResult.value = ''
}

async function callPlugin() {
  if (!invoking.value) {
    return
  }
  calling.value = true
  error.value = ''
  invokeResult.value = ''
  try {
    const args = JSON.parse(invokeArgs.value || '{}')
    const result = await studioApi.invokePlugin(invoking.value.id, args)
    invokeResult.value = `HTTP ${result.status} · ${result.durationMs} ms\n\n${result.content}`
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '调用失败（参数需为合法 JSON）'
  } finally {
    calling.value = false
  }
}

async function remove(plugin: Plugin) {
  if (!window.confirm(`确定删除插件「${plugin.name}」？`)) {
    return
  }
  try {
    await studioApi.deletePlugin(plugin.id)
    plugins.value = plugins.value.filter((item) => item.id !== plugin.id)
  } catch (ex) {
    error.value = ex instanceof ApiRequestError ? ex.message : '删除失败'
  }
}
</script>

<style scoped>
.create-panel,
.import-panel {
  margin-bottom: 16px;
}

.create-panel .field {
  min-width: 200px;
}

.create-panel .grow {
  flex: 1;
}

.section-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
}

.plugin-name {
  font-weight: 500;
}

.url-cell {
  max-width: 360px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.panel-title {
  font-size: 14px;
  font-weight: 600;
}
</style>
