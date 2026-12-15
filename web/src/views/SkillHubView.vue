<template>
  <div>
    <div class="page-head">
      <div>
        <h1 class="page-title">Skills Hub</h1>
        <p class="page-sub">把常用的提示词能力沉淀为技能，可被 Agent 引用，也能在此直接试运行。</p>
      </div>
      <button class="btn btn-primary" @click="startCreate">新建技能</button>
    </div>

    <div v-if="error" class="alert alert-error">{{ error }}</div>

    <div v-if="formVisible" class="card card-pad create-panel">
      <div class="row row-wrap">
        <input v-model="form.name" class="input" placeholder="技能名称" style="max-width: 220px" />
        <input v-model="form.category" class="input" placeholder="分类，例如 文本" style="max-width: 140px" />
        <input v-model="form.description" class="input" placeholder="一句话描述" style="max-width: 320px" />
      </div>
      <div class="field mt-16">
        <label>系统提示词</label>
        <textarea v-model="form.prompt" class="textarea" rows="6" placeholder="描述这个技能如何处理输入" />
      </div>
      <label class="check-row">
        <input v-model="form.enabled" type="checkbox" />启用
      </label>
      <div class="row mt-16">
        <button class="btn btn-primary" :disabled="busy || !form.name.trim() || !form.prompt.trim()" @click="submit">
          {{ editingId ? '保存修改' : '创建技能' }}
        </button>
        <button class="btn" @click="closeForm">取消</button>
      </div>
    </div>

    <div v-if="loading" class="empty"><span class="spinner" /> 加载中</div>
    <div v-else class="grid-cards">
      <div v-for="skill in skills" :key="skill.id" class="card skill-card">
        <div class="row">
          <span class="title space">{{ skill.name }}</span>
          <span v-if="skill.builtin" class="tag tag-skill">内置</span>
          <span class="tag">{{ skill.category }}</span>
          <span v-if="skill.publishedVersion" class="tag tag-ready">已发布 v{{ skill.publishedVersion }}</span>
          <span v-else class="tag">未发布</span>
        </div>
        <div class="desc">{{ skill.description || '未填写描述' }}</div>
        <div class="row row-wrap mt-16">
          <span class="muted">已调用 {{ skill.usageCount }} 次</span>
          <span v-if="!skill.enabled" class="tag">已停用</span>
        </div>
        <div class="row row-wrap mt-16">
          <button class="btn btn-sm btn-primary" @click="openRun(skill)">试运行</button>
          <button class="btn btn-sm" @click="publish(skill)">发布</button>
          <button class="btn btn-sm" @click="startEdit(skill)">编辑</button>
          <button class="btn btn-sm" @click="toggleSkill(skill)">{{ skill.enabled ? '停用' : '启用' }}</button>
          <button v-if="!skill.builtin" class="btn btn-sm btn-danger" @click="remove(skill)">删除</button>
        </div>
      </div>
    </div>

    <div v-if="runTarget" class="card card-pad run-panel">
      <div class="row">
        <div class="inspector-title">试运行：{{ runTarget.name }}</div>
        <span class="space" />
        <button class="btn btn-sm" @click="runTarget = null">关闭</button>
      </div>
      <div class="field mt-16">
        <label>输入</label>
        <textarea v-model="runInput" class="textarea" rows="4" placeholder="粘贴一段文本，或输入要解释的术语" />
      </div>
      <button class="btn btn-primary" :disabled="running || !runInput.trim()" @click="run">
        <span v-if="running" class="spinner" /><span v-else>运行</span>
      </button>
      <div v-if="runOutput" class="code-block mt-16">{{ runOutput }}</div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { studioApi } from '@/api/studio'
import type { Skill } from '@/api/types'

const skills = ref<Skill[]>([])
const loading = ref(true)
const busy = ref(false)
const running = ref(false)
const error = ref('')

const formVisible = ref(false)
const editingId = ref('')
const form = reactive({ name: '', category: '文本', description: '', prompt: '', enabled: true })

const runTarget = ref<Skill | null>(null)
const runInput = ref('')
const runOutput = ref('')

async function load() {
  loading.value = true
  try {
    skills.value = await studioApi.skills()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    loading.value = false
  }
}

function startCreate() {
  editingId.value = ''
  form.name = ''
  form.category = '文本'
  form.description = ''
  form.prompt = ''
  form.enabled = true
  formVisible.value = true
}

function startEdit(skill: Skill) {
  editingId.value = skill.id
  form.name = skill.name
  form.category = skill.category
  form.description = skill.description || ''
  form.prompt = skill.prompt
  form.enabled = skill.enabled
  formVisible.value = true
}

function closeForm() {
  formVisible.value = false
  editingId.value = ''
}

async function submit() {
  busy.value = true
  error.value = ''
  try {
    const body = {
      name: form.name.trim(),
      category: form.category.trim() || '通用',
      description: form.description.trim(),
      prompt: form.prompt,
      enabled: form.enabled
    }
    if (editingId.value) {
      const updated = await studioApi.updateSkill(editingId.value, body)
      skills.value = skills.value.map((item) => (item.id === updated.id ? updated : item))
    } else {
      const created = await studioApi.createSkill(body)
      skills.value = [created, ...skills.value]
    }
    closeForm()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    busy.value = false
  }
}

async function toggleSkill(skill: Skill) {
  try {
    const updated = await studioApi.updateSkill(skill.id, { enabled: !skill.enabled })
    skills.value = skills.value.map((item) => (item.id === updated.id ? updated : item))
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function publish(skill: Skill) {
  const changelog = window.prompt(`发布技能「${skill.name}」，可填写本次变更说明`, '')
  if (changelog === null) {
    return
  }
  error.value = ''
  try {
    const version = await studioApi.publishSkill(skill.id, changelog.trim() || undefined)
    skills.value = skills.value.map((item) =>
      item.id === skill.id ? { ...item, publishedVersion: version.version } : item
    )
  } catch (err) {
    error.value = (err as Error).message
  }
}

async function remove(skill: Skill) {
  if (!window.confirm(`确定删除技能「${skill.name}」？`)) {
    return
  }
  try {
    await studioApi.deleteSkill(skill.id)
    skills.value = skills.value.filter((item) => item.id !== skill.id)
  } catch (err) {
    error.value = (err as Error).message
  }
}

function openRun(skill: Skill) {
  runTarget.value = skill
  runInput.value = ''
  runOutput.value = ''
}

async function run() {
  if (!runTarget.value) {
    return
  }
  running.value = true
  error.value = ''
  runOutput.value = ''
  try {
    const result = await studioApi.runSkill(runTarget.value.id, runInput.value)
    runOutput.value = result.output
    skills.value = await studioApi.skills()
  } catch (err) {
    error.value = (err as Error).message
  } finally {
    running.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.create-panel {
  margin-bottom: 18px;
}

.skill-card {
  padding: 16px 18px;
}

.skill-card .title {
  font-weight: 600;
}

.skill-card .desc {
  color: var(--text-muted);
  font-size: 12px;
  margin-top: 4px;
}

.check-row {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 13px;
}

.run-panel {
  margin-top: 18px;
}

.inspector-title {
  font-size: 14px;
  font-weight: 600;
}
</style>
