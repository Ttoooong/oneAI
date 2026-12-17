<template>
  <div class="panel-wrap">
    <header class="panel-head">
      <div>
        <h2>模型搬运</h2>
        <p>把整个本体空间导成可读 JSON，或把别处的模型搬进来；同一份文件可进版本库。</p>
      </div>
      <div class="head-actions">
        <button class="btn btn-sm" :disabled="exporting || !spaceId" @click="doExport">
          {{ exporting ? '导出中…' : '导出 JSON' }}
        </button>
      </div>
    </header>

    <div v-if="error" class="alert-error">{{ error }}</div>
    <div v-if="notice" class="alert-ok">{{ notice }}</div>

    <section class="block">
      <div class="block-head">
        <h3>导出</h3>
        <span v-if="bundle" class="tag">
          {{ bundle.groupCount }} 组 · {{ bundle.typeCount }} 类型 · {{ bundle.instanceCount }} 实例 ·
          {{ bundle.edgeCount }} 关系
        </span>
      </div>
      <p class="hint">
        导出内容包含类型定义、类型组、实例、关系与映射，不含租户与空间 ID，可跨环境迁移。
      </p>
      <div v-if="bundle" class="export-actions">
        <button class="btn btn-sm" @click="download">下载文件</button>
        <button class="btn btn-sm" @click="copy">复制到剪贴板</button>
      </div>
      <pre v-if="bundle" class="json-box">{{ pretty }}</pre>
      <div v-else class="empty-line">还没有导出内容，点击右上角「导出 JSON」。</div>
    </section>

    <section class="block">
      <div class="block-head">
        <h3>导入</h3>
        <label class="check">
          <input v-model="overwrite" type="checkbox" />
          同名类型覆盖更新
        </label>
      </div>
      <p class="hint">
        粘贴导出的 JSON（也支持只粘贴 payload 部分）。实例按「类型 apiName + 业务主键」去重，已存在则跳过。
      </p>
      <textarea
        v-model="importText"
        class="textarea import-area"
        rows="10"
        placeholder='{"format":"oneai-ontology-v1","types":[...],"instances":[...]}'
      />
      <div class="import-actions">
        <label class="btn btn-sm file-btn">
          选择文件
          <input type="file" accept="application/json" @change="onFile" />
        </label>
        <button class="btn btn-primary" :disabled="importing || !importText.trim()" @click="doImport">
          {{ importing ? '导入中…' : '开始导入' }}
        </button>
      </div>

      <div v-if="result" class="import-result">
        <div class="result-line">
          导入完成：组 {{ result.groups }}、类型 {{ result.types }}、实例 {{ result.instances }}、关系
          {{ result.edges }}，跳过 {{ result.skipped }} 项。
        </div>
        <ul v-if="result.warnings.length" class="warn-list">
          <li v-for="(warning, index) in result.warnings" :key="index">{{ warning }}</li>
        </ul>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ontologyApi, type ExportBundle, type ImportResult } from '@/api/ontology'

const props = defineProps<{ spaceId: string }>()
const emit = defineEmits<{ changed: [] }>()

const bundle = ref<ExportBundle | null>(null)
const importText = ref('')
const overwrite = ref(true)
const exporting = ref(false)
const importing = ref(false)
const error = ref('')
const notice = ref('')
const result = ref<ImportResult | null>(null)

const pretty = computed(() => (bundle.value ? JSON.stringify(bundle.value.payload, null, 2) : ''))

watch(
  () => props.spaceId,
  () => {
    bundle.value = null
    result.value = null
    notice.value = ''
  }
)

async function doExport() {
  if (!props.spaceId) {
    return
  }
  exporting.value = true
  error.value = ''
  notice.value = ''
  try {
    bundle.value = await ontologyApi.exportSpace(props.spaceId)
    notice.value = `已导出 ${bundle.value.typeCount} 个类型、${bundle.value.instanceCount} 个实例`
  } catch (e) {
    error.value = e instanceof Error ? e.message : '导出失败'
  } finally {
    exporting.value = false
  }
}

function download() {
  if (!bundle.value) {
    return
  }
  const blob = new Blob([JSON.stringify(bundle.value, null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = `${bundle.value.spaceKey || 'ontology'}-${Date.now()}.json`
  link.click()
  URL.revokeObjectURL(url)
}

async function copy() {
  if (!bundle.value) {
    return
  }
  try {
    await navigator.clipboard.writeText(JSON.stringify(bundle.value, null, 2))
    notice.value = '已复制到剪贴板'
  } catch {
    error.value = '复制失败，请手动选择文本复制'
  }
}

function onFile(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  if (!file) {
    return
  }
  const reader = new FileReader()
  reader.onload = () => {
    importText.value = String(reader.result || '')
  }
  reader.readAsText(file)
  target.value = ''
}

async function doImport() {
  if (!props.spaceId || !importText.value.trim()) {
    return
  }
  importing.value = true
  error.value = ''
  notice.value = ''
  result.value = null
  try {
    const parsed = JSON.parse(importText.value)
    result.value = await ontologyApi.importSpace(props.spaceId, {
      bundle: parsed,
      overwrite: overwrite.value
    })
    emit('changed')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '导入失败，请确认 JSON 格式正确'
  } finally {
    importing.value = false
  }
}
</script>

<style scoped>
.panel-wrap {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.panel-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.panel-head h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.panel-head p {
  margin: 4px 0 0;
  font-size: 12.5px;
  color: var(--text-muted);
}

.block {
  padding: 16px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.block-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.block-head h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
}

.hint {
  margin: 0;
  font-size: 11.5px;
  color: var(--text-subtle);
}

.export-actions,
.import-actions {
  display: flex;
  gap: 8px;
  align-items: center;
}

.json-box {
  margin: 0;
  max-height: 320px;
  overflow: auto;
  padding: 12px;
  border-radius: var(--radius-sm);
  background: var(--surface-muted);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11.5px;
  line-height: 1.6;
  white-space: pre-wrap;
}

.import-area {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 12px;
}

.file-btn {
  position: relative;
  overflow: hidden;
  cursor: pointer;
}

.file-btn input {
  position: absolute;
  inset: 0;
  opacity: 0;
  cursor: pointer;
}

.check {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12.5px;
  color: var(--text-muted);
}

.import-result {
  padding: 12px;
  border-radius: var(--radius-sm);
  background: var(--surface-muted);
}

.result-line {
  font-size: 12.5px;
  color: var(--text);
}

.warn-list {
  margin: 8px 0 0;
  padding-left: 18px;
  font-size: 12px;
  color: var(--text-muted);
}

.alert-ok {
  padding: 10px 12px;
  border-radius: var(--radius-sm);
  background: var(--hue-flow-soft);
  color: var(--hue-flow);
  font-size: 12.5px;
}

.empty-line {
  padding: 20px;
  text-align: center;
  font-size: 12.5px;
  color: var(--text-subtle);
}
</style>
