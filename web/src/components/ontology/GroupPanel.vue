<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <header class="panel-head">
      <div>
        <h2>类型组</h2>
        <p>给对象类型与关系类型归类，便于在目录里按域浏览。</p>
      </div>
      <div class="head-actions">
        <input v-model="draft.name" class="input search" placeholder="新组名称" />
        <button class="btn btn-primary btn-sm" :disabled="saving" @click="create">新建组</button>
      </div>
    </header>

    <div v-if="!groups.length" class="empty">还没有类型组。</div>

    <div v-else class="group-list">
      <div v-for="group in groups" :key="group.id" class="group-row">
        <div class="group-info">
          <strong>{{ group.name }}</strong>
          <span class="key mono">{{ group.groupKey }}</span>
          <span v-if="group.description" class="desc">{{ group.description }}</span>
        </div>
        <span class="count">{{ group.typeCount }} 个类型</span>
        <button class="btn btn-sm btn-danger" @click="remove(group)">删除</button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ontologyApi, type OntologyGroup } from '@/api/ontology'

const props = defineProps<{ spaceId: string }>()
const emit = defineEmits<{ changed: [] }>()

const groups = ref<OntologyGroup[]>([])
const error = ref('')
const saving = ref(false)
const draft = ref({ name: '' })

onMounted(load)
watch(() => props.spaceId, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  error.value = ''
  try {
    groups.value = await ontologyApi.groups(props.spaceId)
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

async function create() {
  const name = draft.value.name.trim()
  if (!name) {
    error.value = '组名称不能为空'
    return
  }
  saving.value = true
  error.value = ''
  try {
    const groupKey = `group_${Date.now().toString(36)}`
    await ontologyApi.createGroup(props.spaceId, {
      groupKey,
      name,
      sortOrder: groups.value.length
    })
    draft.value.name = ''
    await load()
    emit('changed')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '创建失败'
  } finally {
    saving.value = false
  }
}

async function remove(group: OntologyGroup) {
  if (!window.confirm(`删除类型组「${group.name}」？组内类型会被解绑但不会删除。`)) {
    return
  }
  try {
    await ontologyApi.removeGroup(group.id)
    await load()
    emit('changed')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '删除失败'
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
  flex-wrap: wrap;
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

.head-actions {
  display: flex;
  gap: 8px;
}

.search {
  width: 180px;
  height: 30px;
  font-size: 13px;
}

.group-list {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.group-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 12px 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.group-info {
  display: flex;
  align-items: baseline;
  gap: 8px;
  min-width: 0;
  flex: 1;
}

.group-info strong {
  font-size: 14px;
}

.key {
  font-size: 11px;
  color: var(--text-subtle);
}

.mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
}

.desc {
  font-size: 12.5px;
  color: var(--text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.count {
  font-size: 12px;
  color: var(--text-muted);
}

.empty {
  padding: 32px;
  text-align: center;
  font-size: 13px;
  color: var(--text-subtle);
  background: var(--surface);
  border: 1px dashed var(--border);
  border-radius: var(--radius);
}
</style>
