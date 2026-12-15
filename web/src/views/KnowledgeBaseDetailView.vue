<template>
  <div>
    <div class="page-head">
      <div class="row head-left">
        <RouterLink to="/knowledge-bases" class="btn btn-sm">返回</RouterLink>
        <div>
          <h1 class="page-title">{{ kb?.name || '知识库' }}</h1>
          <p class="page-sub">{{ kb?.description || '未填写描述' }}</p>
        </div>
      </div>
      <div class="page-actions">
        <span class="tag tag-flow">{{ kb?.documentCount || 0 }} 文档</span>
        <span class="tag">{{ kb?.chunkCount || 0 }} 分块</span>
        <button class="btn btn-sm btn-danger" @click="removeKb">删除知识库</button>
      </div>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>
    <div v-if="tip" class="alert alert-success">{{ tip }}</div>

    <div class="tabs">
      <button class="tab" :class="{ active: tab === 'docs' }" @click="tab = 'docs'">文件</button>
      <button class="tab" :class="{ active: tab === 'search' }" @click="tab = 'search'">检索测试</button>
      <button class="tab" :class="{ active: tab === 'web' }" @click="openWeb">网页同步</button>
      <button class="tab" :class="{ active: tab === 'annotations' }" @click="openAnnotations">标注纠错</button>
      <button class="tab" :class="{ active: tab === 'settings' }" @click="tab = 'settings'">配置</button>
      <button class="tab" :class="{ active: tab === 'members' }" @click="openMembers">成员</button>
    </div>

    <!-- 文件 -->
    <div v-if="tab === 'docs'">
      <div class="card card-pad">
        <div class="import-tabs">
          <button class="chip" :class="{ active: importMode === 'file' }" @click="importMode = 'file'">上传文件</button>
          <button class="chip" :class="{ active: importMode === 'text' }" @click="importMode = 'text'">文本</button>
          <button class="chip" :class="{ active: importMode === 'link' }" @click="importMode = 'link'">网页链接</button>
        </div>

        <div v-if="importMode === 'file'" class="row row-wrap mt-16">
          <input ref="fileInput" type="file" class="input file-input" @change="onFileChange" />
          <input v-model="importTags" class="input" placeholder="标签，逗号分隔（可选）" style="max-width: 220px" />
          <button class="btn btn-primary" :disabled="busy || !selectedFile" @click="uploadAndIngest">
            <span v-if="busy" class="spinner" /><span v-else>上传并训练</span>
          </button>
          <span class="muted">支持 txt / md / csv / json / html / docx / pdf / xlsx / pptx / zip</span>
        </div>

        <div v-if="importMode === 'text'" class="mt-16">
          <div class="field">
            <label>文档名称</label>
            <input v-model="textForm.name" class="input" placeholder="例如 退款政策" />
          </div>
          <div class="field">
            <label>正文</label>
            <textarea v-model="textForm.content" class="textarea" rows="6" placeholder="粘贴需要入库的文本" />
          </div>
          <div class="row">
            <input v-model="importTags" class="input" placeholder="标签，逗号分隔（可选）" style="max-width: 240px" />
            <button class="btn btn-primary" :disabled="busy || !textForm.name || !textForm.content" @click="ingestText">
              训练入库
            </button>
          </div>
        </div>

        <div v-if="importMode === 'link'" class="row row-wrap mt-16">
          <input v-model="linkUrl" class="input" placeholder="https://..." style="max-width: 420px" />
          <input v-model="importTags" class="input" placeholder="标签（可选）" style="max-width: 200px" />
          <button class="btn btn-primary" :disabled="busy || !linkUrl" @click="ingestLink">抓取并训练</button>
          <span class="muted">会抓取网页正文，不执行脚本</span>
        </div>
      </div>

      <div class="card table-scroll mt-16">
        <div v-if="!documents.length" class="empty">还没有文档，先上传一份试试。</div>
        <table v-else>
          <thead>
            <tr>
              <th>名称</th>
              <th style="width: 90px">来源</th>
              <th style="width: 100px">状态</th>
              <th style="width: 80px">分块</th>
              <th>标签</th>
              <th style="width: 190px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="doc in documents" :key="doc.id">
              <td>
                <div class="doc-name">{{ doc.name }}</div>
                <div v-if="doc.errorMessage" class="doc-error">{{ doc.errorMessage }}</div>
              </td>
              <td><span class="tag">{{ sourceLabel(doc.type) }}</span></td>
              <td>
                <span class="tag" :class="statusClass(doc.status)">{{ statusLabel(doc.status) }}</span>
              </td>
              <td>{{ doc.chunkCount }}</td>
              <td>
                <span v-for="tag in doc.tags" :key="tag" class="tag" style="margin-right: 4px">{{ tag }}</span>
              </td>
              <td>
                <div class="row row-wrap">
                  <button class="btn btn-sm" @click="openChunks(doc)">分块</button>
                  <button class="btn btn-sm" :disabled="busy" @click="retrain(doc)">重训</button>
                  <button class="btn btn-sm btn-danger" @click="removeDocument(doc)">删除</button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div v-if="activeDoc" class="card card-pad mt-16">
        <div class="row">
          <div>
            <div class="panel-title">分块：{{ activeDoc.name }}</div>
            <div class="muted">共 {{ chunks.length }} 条，停用或编辑后会自动重算向量</div>
          </div>
          <span class="space" />
          <button class="btn btn-sm" @click="activeDoc = null">收起</button>
        </div>

        <div v-if="chunks.length" class="chunk-list mt-16">
          <div v-for="chunk in chunks" :key="chunk.id" class="chunk-item" :class="{ disabled: !chunk.enabled }">
            <div class="row row-wrap">
              <span class="tag">#{{ chunk.seq + 1 }}</span>
              <span v-if="chunk.pageNo" class="tag tag-flow">第 {{ chunk.pageNo }} 页</span>
              <span class="tag">{{ chunk.tokenCount }} tokens</span>
              <span v-if="chunk.question" class="tag tag-skill">QA</span>
              <span class="space" />
              <label class="check-row">
                <input type="checkbox" :checked="chunk.enabled" @change="toggleChunk(chunk)" />启用
              </label>
              <button class="btn btn-sm" @click="startCorrect(chunk)">纠错</button>
              <button class="btn btn-sm" @click="startEditChunk(chunk)">编辑</button>
              <button class="btn btn-sm btn-danger" @click="removeChunk(chunk)">删除</button>
            </div>
            <div v-if="correctingChunkId === chunk.id" class="mt-16 correction-form">
              <div class="muted">把该分块修正为准确内容，管理员确认后会重建向量。</div>
              <textarea v-model="correctForm.question" class="textarea mt-16" rows="2" placeholder="用户原始问题（可选）" />
              <textarea v-model="correctForm.correction" class="textarea mt-16" rows="5" placeholder="修正后的内容" />
              <div class="row mt-16">
                <button class="btn btn-primary" :disabled="busy || !correctForm.correction.trim()" @click="submitCorrection(chunk)">
                  提交纠错
                </button>
                <button class="btn" @click="correctingChunkId = ''">取消</button>
              </div>
            </div>
            <div v-if="chunk.question" class="chunk-question">问：{{ chunk.question }}</div>
            <div v-if="editingChunkId === chunk.id" class="mt-16">
              <textarea v-model="editForm.question" class="textarea" rows="2" placeholder="问题（QA 模式）" />
              <textarea v-model="editForm.content" class="textarea mt-16" rows="5" />
              <div class="row mt-16">
                <button class="btn btn-primary" :disabled="busy" @click="saveChunk(chunk)">保存</button>
                <button class="btn" @click="editingChunkId = ''">取消</button>
              </div>
            </div>
            <pre v-else class="chunk-text">{{ chunk.content }}</pre>
          </div>
        </div>
        <div v-else class="empty">该文档还没有分块。</div>

        <div class="add-chunk">
          <div class="panel-title">新增分块</div>
          <textarea v-model="newChunk.question" class="textarea" rows="2" placeholder="问题（可选，QA 模式）" />
          <textarea v-model="newChunk.content" class="textarea mt-16" rows="4" placeholder="分块正文" />
          <button class="btn btn-primary mt-16" :disabled="busy || !newChunk.content" @click="addChunk">
            添加到该文档
          </button>
        </div>
      </div>
    </div>

    <!-- 检索测试 -->
    <div v-if="tab === 'search'" class="split">
      <div class="card card-pad">
        <div class="field">
          <label>检索语句</label>
          <textarea v-model="searchForm.query" class="textarea" rows="3" placeholder="例如：会员退款需要什么条件" />
        </div>
        <div class="row row-wrap">
          <div class="field mini">
            <label>检索模式</label>
            <select v-model="searchForm.mode" class="select">
              <option value="HYBRID">混合检索</option>
              <option value="VECTOR">向量检索</option>
              <option value="KEYWORD">关键词检索</option>
            </select>
          </div>
          <div class="field mini">
            <label>TopK</label>
            <input v-model.number="searchForm.topK" class="input" type="number" min="1" max="20" />
          </div>
          <div class="field mini">
            <label>相似度阈值</label>
            <input v-model.number="searchForm.similarity" class="input" type="number" step="0.05" min="0" max="1" />
          </div>
        </div>
        <div class="row row-wrap">
          <label class="check-row"><input v-model="searchForm.rerank" type="checkbox" />模型重排</label>
          <label class="check-row"><input v-model="searchForm.queryExtension" type="checkbox" />查询扩展</label>
          <input v-model="searchTags" class="input" placeholder="按标签过滤，逗号分隔" style="max-width: 220px" />
        </div>
        <button class="btn btn-primary mt-16" :disabled="searching || !searchForm.query.trim()" @click="runSearch">
          <span v-if="searching" class="spinner" /><span v-else>检索</span>
        </button>
        <div v-if="searchMeta" class="muted mt-16">
          模式 {{ searchMeta.mode }} · 命中 {{ searchResult.length }} 条 · 耗时 {{ searchMeta.durationMs }} ms
        </div>
      </div>

      <div class="card card-pad">
        <div v-if="!searchResult.length" class="empty">检索结果会显示在这里。</div>
        <div v-for="(hit, index) in searchResult" :key="hit.chunkId" class="hit">
          <div class="row">
            <span class="tag tag-flow">#{{ index + 1 }}</span>
            <span class="muted">{{ hit.documentName }}</span>
            <span v-if="hit.pageNo" class="tag">第 {{ hit.pageNo }} 页</span>
            <span class="space" />
            <span class="tag">{{ hit.score.toFixed(4) }}</span>
          </div>
          <div v-if="hit.question" class="chunk-question">问：{{ hit.question }}</div>
          <pre class="chunk-text">{{ hit.content }}</pre>
        </div>
      </div>
    </div>

    <!-- 网页同步 -->
    <div v-if="tab === 'web'" class="card card-pad">
      <div class="panel-title">网页数据源</div>
      <p class="muted">按周期抓取网页，内容变化时自动重建同一文档；首次同步会立即入库。</p>
      <div class="row row-wrap mt-16">
        <input v-model="webForm.url" class="input" placeholder="https://..." style="max-width: 420px" />
        <input v-model="webForm.name" class="input" placeholder="名称（可选）" style="max-width: 200px" />
        <select v-model.number="webForm.intervalMinutes" class="select" style="max-width: 150px">
          <option :value="30">每 30 分钟</option>
          <option :value="360">每 6 小时</option>
          <option :value="1440">每天</option>
          <option :value="10080">每周</option>
        </select>
        <button class="btn btn-primary" :disabled="busy || !webForm.url.trim()" @click="createWebSource">
          添加数据源
        </button>
      </div>

      <div v-if="!webSources.length" class="empty">还没有网页数据源。</div>
      <table v-else class="mt-16">
        <thead>
          <tr>
            <th>网页</th>
            <th style="width: 110px">间隔</th>
            <th style="width: 110px">最近状态</th>
            <th style="width: 170px">最近同步</th>
            <th style="width: 180px">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="source in webSources" :key="source.id">
            <td>
              <div class="doc-name">{{ source.name || source.url }}</div>
              <div class="muted">{{ source.url }}</div>
              <div v-if="source.lastError" class="doc-error">{{ source.lastError }}</div>
            </td>
            <td>{{ intervalLabel(source.intervalMinutes) }}</td>
            <td>
              <span class="tag" :class="source.lastStatus === 'FAILED' ? 'tag-failed' : 'tag-ok'">
                {{ source.lastStatus || '待同步' }}
              </span>
            </td>
            <td class="muted">{{ source.lastSyncAt ? formatTime(source.lastSyncAt) : '-' }}</td>
            <td class="row">
              <button class="btn btn-sm btn-primary" :disabled="busy" @click="syncWebSource(source)">立即同步</button>
              <button class="btn btn-sm btn-danger" @click="removeWebSource(source)">删除</button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <!-- 标注纠错 -->
    <div v-if="tab === 'annotations'" class="card card-pad">
      <div class="panel-title">标注纠错记录</div>
      <p class="muted">用户提交的分块纠错，管理员确认后写回分块并重建向量。</p>
      <div v-if="!annotations.length" class="empty">还没有纠错记录。</div>
      <div v-for="item in annotations" :key="item.id" class="annotation-item">
        <div class="row row-wrap">
          <span class="tag" :class="item.status === 'APPLIED' ? 'tag-ok' : item.status === 'REJECTED' ? 'tag-failed' : 'tag-processing'">
            {{ item.status }}
          </span>
          <span class="muted">分块 {{ item.chunkId.slice(0, 8) }} · {{ formatTime(item.createdAt) }}</span>
          <span class="space" />
          <template v-if="item.status === 'PENDING'">
            <button class="btn btn-sm btn-primary" @click="applyAnnotation(item)">采纳</button>
            <button class="btn btn-sm" @click="rejectAnnotation(item)">拒绝</button>
          </template>
        </div>
        <div v-if="item.question" class="chunk-question">问：{{ item.question }}</div>
        <pre class="chunk-text">{{ item.correction }}</pre>
        <div v-if="item.note" class="muted">备注：{{ item.note }}</div>
      </div>
    </div>

    <!-- 配置 -->
    <div v-if="tab === 'settings'" class="card card-pad">
      <div class="settings-grid">
        <div class="field">
          <label>分块模式</label>
          <select v-model="settingsForm.chunkMode" class="select">
            <option value="SIZE">固定长度（推荐）</option>
            <option value="PARAGRAPH">按段落</option>
            <option value="CHAR">按字符</option>
            <option value="AI">AI 语义分块</option>
          </select>
        </div>
        <div class="field">
          <label>分块大小（字符）</label>
          <input v-model.number="settingsForm.chunkSize" class="input" type="number" min="100" max="4000" />
        </div>
        <div class="field">
          <label>段落分隔符</label>
          <input v-model="settingsForm.delimiter" class="input" placeholder="\n\n" />
        </div>
        <div class="field">
          <label>重叠字符</label>
          <input v-model.number="settingsForm.overlap" class="input" type="number" min="0" max="500" />
        </div>
        <div class="field">
          <label>训练模式</label>
          <select v-model="settingsForm.trainingMode" class="select">
            <option value="CHUNK">常规分块</option>
            <option value="QA">QA 问答对（用模型生成问题）</option>
          </select>
        </div>
        <div class="field">
          <label>默认检索模式</label>
          <select v-model="settingsForm.searchMode" class="select">
            <option value="HYBRID">混合检索</option>
            <option value="VECTOR">向量检索</option>
            <option value="KEYWORD">关键词检索</option>
          </select>
        </div>
        <div class="field">
          <label>默认 TopK</label>
          <input v-model.number="settingsForm.topK" class="input" type="number" min="1" max="20" />
        </div>
        <div class="field">
          <label>默认相似度阈值</label>
          <input v-model.number="settingsForm.similarity" class="input" type="number" step="0.05" min="0" max="1" />
        </div>
      </div>
      <div class="row row-wrap">
        <label class="check-row"><input v-model="settingsForm.rerank" type="checkbox" />默认开启模型重排</label>
        <label class="check-row"><input v-model="settingsForm.queryExtension" type="checkbox" />默认开启查询扩展</label>
      </div>
      <div class="alert alert-info mt-16">
        配置只影响之后入库的文档；已有文档请在「文件」页点「重训」重新分块与向量化。
      </div>
      <button class="btn btn-primary" :disabled="busy" @click="saveSettings">保存配置</button>
    </div>

    <!-- 成员 -->
    <div v-if="tab === 'members'" class="card card-pad">
      <div class="row row-wrap">
        <input v-model="memberForm.email" class="input" placeholder="成员邮箱（需已注册）" style="max-width: 280px" />
        <select v-model="memberForm.role" class="select" style="max-width: 140px">
          <option value="ADMIN">管理员</option>
          <option value="MEMBER">成员</option>
          <option value="VIEWER">只读</option>
        </select>
        <button class="btn btn-primary" :disabled="busy || !memberForm.email" @click="addMember">添加成员</button>
      </div>
      <div class="table-scroll mt-16">
        <div v-if="!members.length" class="empty">还没有添加成员。</div>
        <table v-else>
          <thead>
            <tr>
              <th>邮箱</th>
              <th>名称</th>
              <th style="width: 160px">角色</th>
              <th style="width: 90px">操作</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="member in members" :key="member.id">
              <td>{{ member.email }}</td>
              <td>{{ member.displayName }}</td>
              <td>
                <select :value="member.role" class="select" @change="onRoleChange(member, $event)">
                  <option value="OWNER">所有者</option>
                  <option value="ADMIN">管理员</option>
                  <option value="MEMBER">成员</option>
                  <option value="VIEWER">只读</option>
                </select>
              </td>
              <td><button class="btn btn-sm btn-danger" @click="removeMember(member)">移除</button></td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import { uploadFile } from '@/api/client'
import { kbApi } from '@/api/knowledge'
import type {
  ChunkView,
  DocumentView,
  KbAnnotation,
  KbMember,
  KbSettings,
  KbView,
  SearchHit,
  WebSource
} from '@/api/types'

const route = useRoute()
const router = useRouter()
const kbId = ref(String(route.params.kbId || ''))

const kb = ref<KbView | null>(null)
const documents = ref<DocumentView[]>([])
const members = ref<KbMember[]>([])
const chunks = ref<ChunkView[]>([])
const activeDoc = ref<DocumentView | null>(null)

const tab = ref('docs')
const importMode = ref('file')
const error = ref('')
const tip = ref('')
const busy = ref(false)
const searching = ref(false)

const fileInput = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)
const importTags = ref('')
const textForm = reactive({ name: '', content: '' })
const linkUrl = ref('')

const editingChunkId = ref('')
const editForm = reactive({ content: '', question: '' })
const newChunk = reactive({ content: '', question: '' })
const correctingChunkId = ref('')
const correctForm = reactive({ question: '', correction: '' })

const webSources = ref<WebSource[]>([])
const webForm = reactive({ url: '', name: '', intervalMinutes: 1440 })
const annotations = ref<KbAnnotation[]>([])

const searchForm = reactive({
  query: '',
  mode: 'HYBRID',
  topK: 5,
  similarity: 0.2,
  rerank: false,
  queryExtension: false
})
const searchTags = ref('')
const searchResult = ref<SearchHit[]>([])
const searchMeta = ref<{ mode: string; durationMs: number } | null>(null)

const settingsForm = reactive<KbSettings>({
  chunkMode: 'SIZE',
  chunkSize: 600,
  delimiter: '\n\n',
  overlap: 80,
  trainingMode: 'CHUNK',
  searchMode: 'HYBRID',
  topK: 5,
  similarity: 0.2,
  rerank: false,
  queryExtension: false
})

const memberForm = reactive({ email: '', role: 'MEMBER' })

function splitTags(value: string): string[] {
  return value
    .split(/[,，\s]+/)
    .map((item) => item.trim())
    .filter(Boolean)
}

async function load() {
  error.value = ''
  try {
    const detail = await kbApi.get(kbId.value)
    kb.value = detail
    Object.assign(settingsForm, detail.settings || {})
    documents.value = await kbApi.documents(kbId.value)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function showTip(message: string) {
  tip.value = message
  window.setTimeout(() => {
    tip.value = ''
  }, 3000)
}

function onFileChange(event: Event) {
  const target = event.target as HTMLInputElement
  selectedFile.value = target.files && target.files[0] ? target.files[0] : null
}

async function refreshAll() {
  documents.value = await kbApi.documents(kbId.value)
  kb.value = await kbApi.get(kbId.value)
}

async function uploadAndIngest() {
  if (!selectedFile.value) {
    return
  }
  busy.value = true
  error.value = ''
  try {
    const uploaded = await uploadFile(selectedFile.value)
    const doc = await kbApi.ingestFile(kbId.value, {
      fileId: uploaded.fileId,
      tags: splitTags(importTags.value)
    })
    showTip(`已入库：${doc.name}（${doc.chunkCount} 个分块）`)
    selectedFile.value = null
    if (fileInput.value) {
      fileInput.value.value = ''
    }
    await refreshAll()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function ingestText() {
  busy.value = true
  error.value = ''
  try {
    const doc = await kbApi.ingestText(kbId.value, {
      name: textForm.name,
      content: textForm.content,
      tags: splitTags(importTags.value)
    })
    showTip(`已入库：${doc.name}（${doc.chunkCount} 个分块）`)
    textForm.name = ''
    textForm.content = ''
    await refreshAll()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function ingestLink() {
  busy.value = true
  error.value = ''
  try {
    const doc = await kbApi.ingestLink(kbId.value, {
      url: linkUrl.value,
      tags: splitTags(importTags.value)
    })
    showTip(`已抓取：${doc.name}（${doc.chunkCount} 个分块）`)
    linkUrl.value = ''
    await refreshAll()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function retrain(doc: DocumentView) {
  busy.value = true
  error.value = ''
  try {
    const updated = await kbApi.retrain(kbId.value, doc.id)
    showTip(`已重新训练：${updated.name}（${updated.chunkCount} 个分块）`)
    await refreshAll()
    if (activeDoc.value?.id === doc.id) {
      chunks.value = await kbApi.chunks(kbId.value, doc.id)
    }
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function removeDocument(doc: DocumentView) {
  if (!window.confirm(`确定删除文档「${doc.name}」？`)) {
    return
  }
  try {
    await kbApi.deleteDocument(kbId.value, doc.id)
    if (activeDoc.value?.id === doc.id) {
      activeDoc.value = null
      chunks.value = []
    }
    await refreshAll()
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function openChunks(doc: DocumentView) {
  activeDoc.value = doc
  editingChunkId.value = ''
  try {
    chunks.value = await kbApi.chunks(kbId.value, doc.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function startEditChunk(chunk: ChunkView) {
  editingChunkId.value = chunk.id
  editForm.content = chunk.content
  editForm.question = chunk.question || ''
}

async function saveChunk(chunk: ChunkView) {
  busy.value = true
  try {
    await kbApi.updateChunk(kbId.value, chunk.id, {
      content: editForm.content,
      question: editForm.question
    })
    editingChunkId.value = ''
    if (activeDoc.value) {
      chunks.value = await kbApi.chunks(kbId.value, activeDoc.value.id)
    }
    showTip('分块已保存并重算向量')
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function toggleChunk(chunk: ChunkView) {
  try {
    await kbApi.updateChunk(kbId.value, chunk.id, { enabled: !chunk.enabled })
    if (activeDoc.value) {
      chunks.value = await kbApi.chunks(kbId.value, activeDoc.value.id)
    }
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function removeChunk(chunk: ChunkView) {
  if (!window.confirm('确定删除该分块？')) {
    return
  }
  try {
    await kbApi.deleteChunk(kbId.value, chunk.id)
    if (activeDoc.value) {
      chunks.value = await kbApi.chunks(kbId.value, activeDoc.value.id)
      await refreshAll()
    }
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function addChunk() {
  if (!activeDoc.value) {
    return
  }
  busy.value = true
  try {
    await kbApi.addChunk(kbId.value, activeDoc.value.id, {
      content: newChunk.content,
      question: newChunk.question || undefined
    })
    newChunk.content = ''
    newChunk.question = ''
    chunks.value = await kbApi.chunks(kbId.value, activeDoc.value.id)
    await refreshAll()
    showTip('已新增分块')
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function runSearch() {
  searching.value = true
  error.value = ''
  try {
    const response = await kbApi.search(kbId.value, {
      query: searchForm.query,
      topK: searchForm.topK,
      mode: searchForm.mode,
      similarity: searchForm.similarity,
      rerank: searchForm.rerank,
      queryExtension: searchForm.queryExtension,
      tags: splitTags(searchTags.value)
    })
    searchResult.value = response.hits
    searchMeta.value = { mode: response.mode, durationMs: response.durationMs }
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    searching.value = false
  }
}

async function saveSettings() {
  busy.value = true
  try {
    kb.value = await kbApi.update(kbId.value, { settings: settingsForm })
    showTip('配置已保存')
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function openMembers() {
  tab.value = 'members'
  try {
    members.value = await kbApi.members(kbId.value)
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function openWeb() {
  tab.value = 'web'
  try {
    webSources.value = await kbApi.webSources(kbId.value)
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function createWebSource() {
  busy.value = true
  error.value = ''
  try {
    const source = await kbApi.createWebSource(kbId.value, {
      url: webForm.url.trim(),
      name: webForm.name.trim() || undefined,
      intervalMinutes: webForm.intervalMinutes
    })
    webSources.value = [source, ...webSources.value]
    webForm.url = ''
    webForm.name = ''
    showTip('数据源已创建，可点击「立即同步」立即抓取')
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function syncWebSource(source: WebSource) {
  busy.value = true
  error.value = ''
  try {
    const updated = await kbApi.syncWebSource(kbId.value, source.id)
    webSources.value = webSources.value.map((item) => (item.id === updated.id ? updated : item))
    showTip(updated.lastStatus === 'UNCHANGED' ? '内容未变化，已跳过重建' : '同步完成')
    await refreshAll()
  } catch (err) {
    error.value = (err as Error).message
    webSources.value = await kbApi.webSources(kbId.value)
  } finally {
    busy.value = false
  }
}

async function removeWebSource(source: WebSource) {
  if (!window.confirm('确定删除该网页数据源？已入库的文档不会被删除。')) {
    return
  }
  try {
    await kbApi.deleteWebSource(kbId.value, source.id)
    webSources.value = webSources.value.filter((item) => item.id !== source.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function intervalLabel(minutes: number) {
  if (minutes % 10080 === 0) return `${minutes / 10080} 周`
  if (minutes % 1440 === 0) return `${minutes / 1440} 天`
  if (minutes % 60 === 0) return `${minutes / 60} 小时`
  return `${minutes} 分钟`
}

async function openAnnotations() {
  tab.value = 'annotations'
  try {
    annotations.value = await kbApi.annotations(kbId.value)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function startCorrect(chunk: ChunkView) {
  correctingChunkId.value = chunk.id
  correctForm.question = chunk.question || ''
  correctForm.correction = chunk.content
}

async function submitCorrection(chunk: ChunkView) {
  busy.value = true
  error.value = ''
  try {
    await kbApi.createAnnotation(kbId.value, {
      chunkId: chunk.id,
      question: correctForm.question.trim() || undefined,
      correction: correctForm.correction.trim()
    })
    correctingChunkId.value = ''
    showTip('纠错已提交，等待管理员在「标注纠错」中确认')
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function applyAnnotation(item: KbAnnotation) {
  try {
    const updated = await kbApi.applyAnnotation(kbId.value, item.id)
    annotations.value = annotations.value.map((entry) => (entry.id === updated.id ? updated : entry))
    if (activeDoc.value) {
      chunks.value = await kbApi.chunks(kbId.value, activeDoc.value.id)
    }
    showTip('已采纳纠错，分块与向量已更新')
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function rejectAnnotation(item: KbAnnotation) {
  try {
    const updated = await kbApi.rejectAnnotation(kbId.value, item.id)
    annotations.value = annotations.value.map((entry) => (entry.id === updated.id ? updated : entry))
  } catch (err) {
    error.value = (err as Error).message
  }
}

function formatTime(value: string) {
  return value ? new Date(value).toLocaleString('zh-CN', { hour12: false }) : '-'
}

async function addMember() {
  busy.value = true
  try {
    const member = await kbApi.addMember(kbId.value, {
      email: memberForm.email.trim(),
      role: memberForm.role
    })
    members.value = [...members.value, member]
    memberForm.email = ''
    showTip('已添加成员')
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function changeRole(member: KbMember, role: string) {
  try {
    const updated = await kbApi.changeRole(kbId.value, member.id, role)
    members.value = members.value.map((item) => (item.id === updated.id ? updated : item))
  } catch (err) {
    error.value = (err as Error).message
  }
}

function onRoleChange(member: KbMember, event: Event) {
  const target = event.target as HTMLSelectElement
  changeRole(member, target.value)
}

async function removeMember(member: KbMember) {
  try {
    await kbApi.removeMember(kbId.value, member.id)
    members.value = members.value.filter((item) => item.id !== member.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function removeKb() {
  if (!window.confirm('确定删除该知识库及其全部数据？')) {
    return
  }
  try {
    await kbApi.remove(kbId.value)
    router.push('/knowledge-bases')
  } catch (err) {
    error.value = (err as Error).message
  }
}

function statusLabel(status: string) {
  if (status === 'READY') return '已就绪'
  if (status === 'PROCESSING') return '训练中'
  if (status === 'FAILED') return '失败'
  return status
}

function statusClass(status: string) {
  if (status === 'READY') return 'tag-ready'
  if (status === 'PROCESSING') return 'tag-processing'
  if (status === 'FAILED') return 'tag-failed'
  return ''
}

function sourceLabel(type: string) {
  if (type === 'FILE') return '文件'
  if (type === 'LINK') return '链接'
  if (type === 'TEXT') return '文本'
  return type || '文件'
}

watch(
  () => route.params.kbId,
  (value) => {
    kbId.value = String(value || '')
    load()
  }
)

onMounted(load)
</script>

<style scoped>
.head-left {
  align-items: flex-start;
  gap: 14px;
}

.import-tabs {
  display: flex;
  gap: 8px;
}

.chip {
  height: 30px;
  padding: 0 14px;
  border-radius: 999px;
  border: 1px solid var(--border);
  background: var(--surface);
  font-size: 13px;
  color: var(--text-muted);
}

.chip.active {
  background: #eaf1fd;
  border-color: #c7dbfe;
  color: var(--primary);
  font-weight: 500;
}

.file-input {
  max-width: 340px;
  padding: 6px 10px;
}

.doc-name {
  font-weight: 500;
}

.doc-error {
  font-size: 12px;
  color: var(--danger);
  margin-top: 2px;
}

.panel-title {
  font-size: 14px;
  font-weight: 600;
}

.chunk-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-height: 560px;
  overflow-y: auto;
}

.chunk-item {
  border: 1px solid var(--border);
  border-radius: 10px;
  padding: 12px;
  background: #fafbfc;
}

.chunk-item.disabled {
  opacity: 0.55;
}

.chunk-question {
  margin-top: 6px;
  font-size: 12.5px;
  color: #1f7a5c;
  background: #e8f6f1;
  border-radius: 6px;
  padding: 6px 8px;
}

.chunk-text {
  margin: 8px 0 0;
  white-space: pre-wrap;
  word-break: break-word;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.7;
  color: var(--text);
}

.add-chunk {
  margin-top: 18px;
  border-top: 1px dashed var(--border);
  padding-top: 14px;
}

.check-row {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-muted);
}

.field.mini {
  width: 150px;
  margin-right: 10px;
}

.settings-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: 4px 20px;
}

.hit {
  border-bottom: 1px solid var(--border);
  padding-bottom: 12px;
  margin-bottom: 12px;
}

.hit:last-child {
  border-bottom: none;
  margin-bottom: 0;
}

.annotation-item {
  border: 1px solid var(--border);
  border-radius: 10px;
  padding: 12px;
  margin-top: 12px;
  background: #fafbfc;
}

.correction-form {
  border-top: 1px dashed var(--border);
  padding-top: 12px;
}
</style>
