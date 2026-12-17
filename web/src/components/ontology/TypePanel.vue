<template>
  <div class="panel-wrap">
    <div v-if="error" class="alert-error">{{ error }}</div>

    <header class="panel-head">
      <div>
        <h2>{{ meta.title }}</h2>
        <p>{{ meta.hint }}</p>
      </div>
      <div class="head-actions">
        <select v-if="groups.length" v-model="groupFilter" class="select filter">
          <option value="">全部类型组</option>
          <option v-for="group in groups" :key="group.id" :value="group.id">{{ group.name }}</option>
        </select>
        <input v-model="keyword" class="input search" :placeholder="`搜索${meta.title}`" />
        <button class="btn btn-primary btn-sm" @click="openCreate">新建{{ meta.unit }}</button>
      </div>
    </header>

    <div v-if="!filtered.length" class="empty">
      {{ meta.empty }}
    </div>

    <div v-else class="type-list">
      <article v-for="type in filtered" :key="type.id" class="type-card">
        <header class="type-head">
          <span class="type-badge" :class="`kind-${type.kind.toLowerCase()}`">{{ meta.badge }}</span>
          <div class="type-title">
            <strong>{{ type.displayName }}</strong>
            <span class="api-name">{{ type.apiName }}</span>
          </div>
          <span v-if="type.groupName" class="tag">{{ type.groupName }}</span>
          <span v-if="type.status === 'HIDDEN'" class="tag tag-processing">已隐藏</span>
          <span v-if="type.kind === 'OBJECT'" class="count">{{ type.instanceCount }} 个实例</span>
        </header>

        <p v-if="type.description" class="type-desc">{{ type.description }}</p>

        <div v-if="type.kind === 'RELATION' && type.relationSpec" class="relation-line">
          <code>{{ type.relationSpec.sourceTypeApiName || '任意' }}</code>
          <span class="arrow">→</span>
          <code>{{ type.relationSpec.targetTypeApiName || '任意' }}</code>
          <span class="cardinality">{{ cardinalityText(type.relationSpec.cardinality) }}</span>
        </div>

        <div v-if="type.properties?.length" class="prop-list">
          <span v-for="prop in type.properties" :key="prop.apiName" class="prop-chip">
            {{ prop.displayName }}
            <em>{{ prop.propertyType || 'TEXT' }}</em>
            <i v-if="prop.required" class="req">*</i>
          </span>
        </div>

        <div v-if="type.kind === 'ACTION' && type.actionSpec" class="meta-line">
          参数 {{ type.actionSpec.parameters?.length || 0 }} 个
          <span v-if="type.actionSpec.requiresApproval" class="tag tag-warning">需审批</span>
        </div>
        <div v-if="type.kind === 'FUNCTION' && type.functionSpec" class="meta-line">
          返回 {{ type.functionSpec.returnType || '未定义' }} · 参数
          {{ type.functionSpec.parameters?.length || 0 }} 个
        </div>
        <div v-if="type.kind === 'RULE' && type.ruleSpec" class="rule-line">
          <span class="tag" :class="type.ruleSpec.asConstraint ? 'tag-warning' : 'tag-processing'">
            {{ type.ruleSpec.asConstraint ? '约束' : '推理' }}
          </span>
          <span class="tag">{{ type.ruleSpec.severity || 'ERROR' }}</span>
          <code class="rule-code">{{ type.ruleSpec.condition || '未设置条件' }}</code>
        </div>
        <div v-if="type.kind === 'RULE' && type.ruleSpec?.consequence" class="meta-line">
          → {{ type.ruleSpec.consequence }}
        </div>
        <div v-if="type.kind === 'RESPONSIBILITY' && type.responsibilitySpec" class="meta-line">
          {{ type.responsibilitySpec.orgUnit || '未归属组织' }} ·
          {{ type.responsibilitySpec.role || '未设置角色' }}
        </div>
        <div v-if="type.kind === 'PROCESS' && type.processSpec" class="meta-line">
          第 {{ type.processSpec.order ?? 1 }} 步 · {{ type.processSpec.owner || '未指定责任人' }}
        </div>

        <footer class="type-foot">
          <button v-if="type.kind === 'FUNCTION'" class="btn btn-sm" @click="openInvoke(type)">调用</button>
          <button class="btn btn-sm" @click="openEdit(type)">编辑</button>
          <button class="btn btn-sm btn-danger" @click="remove(type)">删除</button>
        </footer>
      </article>
    </div>

    <div v-if="dialog" class="modal-mask" @click.self="dialog = false">
      <div class="modal modal-wide">
        <h3>{{ editingId ? '编辑' : '新建' }}{{ meta.unit }}</h3>

        <div class="form-grid">
          <div v-if="!editingId" class="field">
            <label>类型名（apiName）</label>
            <input v-model="form.apiName" class="input" placeholder="例如 Coupling" :disabled="!!editingId" />
          </div>
          <div class="field">
            <label>展示名</label>
            <input v-model="form.displayName" class="input" placeholder="例如 联轴器" />
          </div>
          <div class="field">
            <label>类型组</label>
            <select v-model="form.groupId" class="select">
              <option value="">不分组</option>
              <option v-for="group in groups" :key="group.id" :value="group.id">{{ group.name }}</option>
            </select>
          </div>
          <div v-if="editingId" class="field">
            <label>状态</label>
            <select v-model="form.status" class="select">
              <option value="ACTIVE">正常</option>
              <option value="HIDDEN">隐藏</option>
            </select>
          </div>
        </div>

        <div class="field">
          <label>描述</label>
          <textarea v-model="form.description" class="textarea" rows="2" placeholder="这个类型代表什么" />
        </div>

        <div v-if="kind === 'RELATION'" class="sub-block">
          <div class="sub-title">关系两端</div>
          <div class="form-grid">
            <div class="field">
              <label>起点对象类型</label>
              <select v-model="form.relationSpec.sourceTypeApiName" class="select">
                <option value="">任意</option>
                <option v-for="item in objectTypes" :key="item.id" :value="item.apiName">
                  {{ item.displayName }}
                </option>
              </select>
            </div>
            <div class="field">
              <label>终点对象类型</label>
              <select v-model="form.relationSpec.targetTypeApiName" class="select">
                <option value="">任意</option>
                <option v-for="item in objectTypes" :key="item.id" :value="item.apiName">
                  {{ item.displayName }}
                </option>
              </select>
            </div>
            <div class="field">
              <label>基数</label>
              <select v-model="form.relationSpec.cardinality" class="select">
                <option value="MANY_TO_MANY">多对多</option>
                <option value="ONE_TO_ONE">一对一</option>
                <option value="ONE_TO_MANY">一对多</option>
                <option value="MANY_TO_ONE">多对一</option>
              </select>
            </div>
          </div>
        </div>

        <div v-if="kind === 'OBJECT' || kind === 'ACTION' || kind === 'FUNCTION'" class="sub-block">
          <div class="sub-title">
            {{ kind === 'OBJECT' ? '属性定义' : '参数定义' }}
            <button class="btn btn-sm" @click="addProperty">添加</button>
          </div>
          <div v-if="!activeProperties.length" class="hint-block">还没有定义，点击添加。</div>
          <div v-else class="prop-editor">
            <div v-for="(prop, index) in activeProperties" :key="index" class="prop-row">
              <input v-model="prop.apiName" class="input" placeholder="apiName" />
              <input v-model="prop.displayName" class="input" placeholder="展示名" />
              <select v-model="prop.propertyType" class="select">
                <option value="TEXT">文本</option>
                <option value="NUMBER">数字</option>
                <option value="BOOLEAN">布尔</option>
                <option value="DATE">日期</option>
                <option value="DATETIME">日期时间</option>
                <option value="ENUM">枚举</option>
                <option value="REFERENCE">引用</option>
                <option value="JSON">JSON</option>
              </select>
              <label class="check">
                <input v-model="prop.required" type="checkbox" />
                必填
              </label>
              <input v-model="prop.description" class="input" placeholder="说明" />
              <button class="btn btn-sm btn-danger" @click="activeProperties.splice(index, 1)">删</button>
            </div>
          </div>
        </div>

        <div v-if="kind === 'ACTION'" class="sub-block">
          <div class="sub-title">执行规则</div>
          <div class="field">
            <label>校验表达式</label>
            <input v-model="form.actionSpec.validationExpression" class="input" placeholder="例如 torque > 0" />
            <p class="field-hint">
              可引用实例属性、动作参数，以及 LINK(关系apiName[, 目标类型]).属性 做一跳跨关系判断。
            </p>
          </div>
          <div class="field">
            <label>效果说明</label>
            <textarea v-model="form.actionSpec.effectDescription" class="textarea" rows="2" placeholder="这个动作会对图谱做什么" />
          </div>
          <div class="field">
            <div class="sub-title">
              属性变更（执行效果）
              <button class="btn btn-sm" @click="addEffect">添加</button>
            </div>
            <div v-if="!form.actionSpec.effects.length" class="hint-block">
              未配置效果的动作在执行时会报错，请至少添加一条属性赋值。
            </div>
            <div v-for="(effect, index) in form.actionSpec.effects" :key="index" class="effect-row">
              <input v-model="effect.property" class="input" placeholder="属性 apiName" />
              <input v-model="effect.expression" class="input" placeholder="表达式，例如 torque * 1.1" />
              <button class="btn btn-sm btn-danger" @click="form.actionSpec.effects.splice(index, 1)">删</button>
            </div>
          </div>
          <label class="check">
            <input v-model="form.actionSpec.requiresApproval" type="checkbox" />
            执行前需要审批
          </label>
        </div>

        <div v-if="kind === 'FUNCTION'" class="sub-block">
          <div class="sub-title">函数体</div>
          <div class="form-grid">
            <div class="field">
              <label>返回类型</label>
              <input v-model="form.functionSpec.returnType" class="input" placeholder="例如 NUMBER" />
            </div>
          </div>
          <div class="field">
            <label>表达式</label>
            <textarea v-model="form.functionSpec.body" class="textarea" rows="3" placeholder="例如 sum(properties.torque)" />
          </div>
        </div>

        <div v-if="kind === 'RULE'" class="sub-block">
          <div class="sub-title">规则定义</div>
          <div class="form-grid">
            <div class="field">
              <label>作用对象类型</label>
              <select v-model="form.ruleSpec.appliesToTypeApiName" class="select">
                <option value="">全部对象类型</option>
                <option v-for="item in objectTypes" :key="item.id" :value="item.apiName">
                  {{ item.displayName }}
                </option>
              </select>
            </div>
            <div class="field">
              <label>严重级别</label>
              <select v-model="form.ruleSpec.severity" class="select">
                <option value="ERROR">ERROR（阻止写入）</option>
                <option value="WARN">WARN（仅提示）</option>
                <option value="INFO">INFO</option>
              </select>
            </div>
          </div>
          <div class="field">
            <label>条件表达式</label>
            <input
              v-model="form.ruleSpec.condition"
              class="input"
              placeholder="例如 price > 0 AND stock >= 10"
            />
            <p class="field-hint">
              支持 = != &gt; &gt;= &lt; &lt;=、CONTAINS、STARTS WITH、IN (...)、IS EMPTY，用 AND / OR 组合。
            </p>
          </div>
          <div class="field">
            <label>结论 / 提示文案</label>
            <textarea
              v-model="form.ruleSpec.consequence"
              class="textarea"
              rows="2"
              placeholder="例如 压力大于 10MPa 判定为高压件"
            />
          </div>
          <div class="rule-switches">
            <label class="check">
              <input v-model="form.ruleSpec.asConstraint" type="checkbox" />
              作为约束（条件不成立时阻止写入）
            </label>
            <label class="check">
              <input v-model="form.ruleSpec.enabled" type="checkbox" />
              启用
            </label>
          </div>
        </div>

        <div v-if="kind === 'RESPONSIBILITY'" class="sub-block">
          <div class="sub-title">职责定义</div>
          <div class="form-grid">
            <div class="field">
              <label>组织单元</label>
              <input v-model="form.responsibilitySpec.orgUnit" class="input" placeholder="例如 传动事业部" />
            </div>
            <div class="field">
              <label>角色</label>
              <input v-model="form.responsibilitySpec.role" class="input" placeholder="例如 工艺工程师" />
            </div>
          </div>
          <div class="field">
            <label>职责说明</label>
            <textarea
              v-model="form.responsibilitySpec.duty"
              class="textarea"
              rows="2"
              placeholder="例如 负责联轴器选型与校核"
            />
          </div>
          <div class="field">
            <label>上级职责 apiName</label>
            <input v-model="form.responsibilitySpec.parentApiName" class="input" placeholder="选填" />
          </div>
        </div>

        <div v-if="kind === 'PROCESS'" class="sub-block">
          <div class="sub-title">流程定义</div>
          <div class="form-grid">
            <div class="field">
              <label>阶段</label>
              <input v-model="form.processSpec.stage" class="input" placeholder="例如 设计评审" />
            </div>
            <div class="field">
              <label>顺序</label>
              <input v-model.number="form.processSpec.order" type="number" class="input" placeholder="1" />
            </div>
            <div class="field">
              <label>责任人</label>
              <input v-model="form.processSpec.owner" class="input" placeholder="例如 张工" />
            </div>
            <div class="field">
              <label>下一阶段 apiName</label>
              <input v-model="form.processSpec.nextApiName" class="input" placeholder="选填" />
            </div>
          </div>
          <div class="form-grid">
            <div class="field">
              <label>输入</label>
              <input v-model="form.processSpec.inputs" class="input" placeholder="例如 需求单" />
            </div>
            <div class="field">
              <label>输出</label>
              <input v-model="form.processSpec.outputs" class="input" placeholder="例如 评审结论" />
            </div>
          </div>
        </div>

        <div class="modal-actions">
          <button class="btn" @click="dialog = false">取消</button>
          <button class="btn btn-primary" :disabled="saving" @click="save">保存</button>
        </div>
      </div>
    </div>
    <div v-if="invokeDialog" class="modal-mask" @click.self="invokeDialog = false">
      <div class="modal">
        <h3>调用函数 · {{ invokeTarget?.displayName }}</h3>
        <div class="field">
          <label>参数（JSON）</label>
          <textarea v-model="invokeParams" class="textarea" rows="4" placeholder='{"torque": 120}' />
        </div>
        <div v-if="invokeResult" class="hint-block">返回值：{{ invokeResult }}</div>
        <div class="modal-actions">
          <button class="btn" @click="invokeDialog = false">关闭</button>
          <button class="btn btn-primary" :disabled="invoking" @click="runInvoke">
            {{ invoking ? '调用中…' : '调用' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ontologyApi, type OntologyGroup, type OntologyType, type PropertyDef } from '@/api/ontology'

const props = defineProps<{
  spaceId: string
  kind: 'OBJECT' | 'RELATION' | 'ACTION' | 'FUNCTION' | 'RULE' | 'RESPONSIBILITY' | 'PROCESS'
}>()
const emit = defineEmits<{ changed: [] }>()

const types = ref<OntologyType[]>([])
const objectTypes = ref<OntologyType[]>([])
const groups = ref<OntologyGroup[]>([])
const keyword = ref('')
const groupFilter = ref('')
const error = ref('')
const dialog = ref(false)
const saving = ref(false)
const editingId = ref('')

const form = ref({
  apiName: '',
  displayName: '',
  description: '',
  groupId: '',
  status: 'ACTIVE',
  properties: [] as PropertyDef[],
  relationSpec: {
    sourceTypeApiName: '',
    targetTypeApiName: '',
    cardinality: 'MANY_TO_MANY',
    directed: true
  },
  actionSpec: {
    parameters: [] as PropertyDef[],
    validationExpression: '',
    effectDescription: '',
    requiresApproval: false,
    effects: [] as { property: string; expression: string }[]
  },
  functionSpec: {
    parameters: [] as PropertyDef[],
    returnType: '',
    body: ''
  },
  ruleSpec: {
    appliesToTypeApiName: '',
    condition: '',
    consequence: '',
    severity: 'ERROR',
    enabled: true,
    asConstraint: false
  },
  responsibilitySpec: {
    orgUnit: '',
    role: '',
    duty: '',
    parentApiName: ''
  },
  processSpec: {
    stage: '',
    order: 1,
    owner: '',
    inputs: '',
    outputs: '',
    nextApiName: ''
  }
})

const meta = computed(() => {
  switch (props.kind) {
    case 'OBJECT':
      return {
        title: '对象类型',
        unit: '对象类型',
        badge: 'OBJ',
        hint: '定义图谱里的实体，例如联轴器、电机、厂商。',
        empty: '还没有对象类型。先定义实体，才能建实例和关系。'
      }
    case 'RELATION':
      return {
        title: '关系类型',
        unit: '关系类型',
        badge: 'REL',
        hint: '定义实体之间的有向关系，例如「适配」「属于」「由…供应」。',
        empty: '还没有关系类型。定义后才能在实例之间连线。'
      }
    case 'ACTION':
      return {
        title: '动作类型',
        unit: '动作类型',
        badge: 'ACT',
        hint: '定义可以对图谱执行的操作，例如「调整额定扭矩」。',
        empty: '还没有动作类型。'
      }
    case 'RULE':
      return {
        title: '业务规则',
        unit: '业务规则',
        badge: 'RULE',
        hint: '约束与推理：条件成立给出结论，或条件不成立时阻止写入。',
        empty: '还没有业务规则。规则可用于数据校验与自动推理。'
      }
    case 'RESPONSIBILITY':
      return {
        title: '组织职责',
        unit: '职责',
        badge: 'ORG',
        hint: '描述组织单元、角色与职责，补齐业务视角的第五个建模维度。',
        empty: '还没有组织职责。'
      }
    case 'PROCESS':
      return {
        title: '流程逻辑',
        unit: '流程阶段',
        badge: 'FLOW',
        hint: '定义业务阶段、顺序与责任人，串起上下游。',
        empty: '还没有流程阶段。'
      }
    default:
      return {
        title: '函数',
        unit: '函数',
        badge: 'FN',
        hint: '定义可复用的计算逻辑，供动作与检索调用。',
        empty: '还没有函数。'
      }
  }
})

const filtered = computed(() => {
  const kw = keyword.value.trim().toLowerCase()
  return types.value.filter((type) => {
    if (groupFilter.value && type.groupId !== groupFilter.value) {
      return false
    }
    if (!kw) {
      return true
    }
    return (
      type.displayName.toLowerCase().includes(kw) ||
      type.apiName.toLowerCase().includes(kw) ||
      (type.description || '').toLowerCase().includes(kw)
    )
  })
})

const activeProperties = computed(() => {
  if (props.kind === 'OBJECT') {
    return form.value.properties
  }
  if (props.kind === 'ACTION') {
    return form.value.actionSpec.parameters
  }
  return form.value.functionSpec.parameters
})

onMounted(load)
watch(() => props.spaceId, load)
watch(() => props.kind, load)

async function load() {
  if (!props.spaceId) {
    return
  }
  error.value = ''
  try {
    types.value = await ontologyApi.types(props.spaceId, props.kind)
    groups.value = await ontologyApi.groups(props.spaceId)
    if (props.kind === 'RELATION' || props.kind === 'RULE') {
      objectTypes.value = await ontologyApi.types(props.spaceId, 'OBJECT')
    }
  } catch (e) {
    error.value = e instanceof Error ? e.message : '加载失败'
  }
}

function resetForm() {
  form.value = {
    apiName: '',
    displayName: '',
    description: '',
    groupId: '',
    status: 'ACTIVE',
    properties: [],
    relationSpec: { sourceTypeApiName: '', targetTypeApiName: '', cardinality: 'MANY_TO_MANY', directed: true },
    actionSpec: {
      parameters: [],
      validationExpression: '',
      effectDescription: '',
      requiresApproval: false,
      effects: []
    },
    functionSpec: { parameters: [], returnType: '', body: '' },
    ruleSpec: {
      appliesToTypeApiName: '',
      condition: '',
      consequence: '',
      severity: 'ERROR',
      enabled: true,
      asConstraint: false
    },
    responsibilitySpec: { orgUnit: '', role: '', duty: '', parentApiName: '' },
    processSpec: { stage: '', order: 1, owner: '', inputs: '', outputs: '', nextApiName: '' }
  }
}

function openCreate() {
  editingId.value = ''
  resetForm()
  dialog.value = true
}

function openEdit(type: OntologyType) {
  editingId.value = type.id
  form.value = {
    apiName: type.apiName,
    displayName: type.displayName,
    description: type.description || '',
    groupId: type.groupId || '',
    status: type.status,
    properties: (type.properties || []).map((prop) => ({ ...prop })),
    relationSpec: {
      sourceTypeApiName: type.relationSpec?.sourceTypeApiName || '',
      targetTypeApiName: type.relationSpec?.targetTypeApiName || '',
      cardinality: type.relationSpec?.cardinality || 'MANY_TO_MANY',
      directed: type.relationSpec?.directed ?? true
    },
    actionSpec: {
      parameters: (type.actionSpec?.parameters || []).map((prop) => ({ ...prop })),
      validationExpression: type.actionSpec?.validationExpression || '',
      effectDescription: type.actionSpec?.effectDescription || '',
      requiresApproval: type.actionSpec?.requiresApproval ?? false,
      effects: (type.actionSpec?.effects || []).map((effect) => ({ ...effect }))
    },
    functionSpec: {
      parameters: (type.functionSpec?.parameters || []).map((prop) => ({ ...prop })),
      returnType: type.functionSpec?.returnType || '',
      body: type.functionSpec?.body || ''
    },
    ruleSpec: {
      appliesToTypeApiName: type.ruleSpec?.appliesToTypeApiName || '',
      condition: type.ruleSpec?.condition || '',
      consequence: type.ruleSpec?.consequence || '',
      severity: type.ruleSpec?.severity || 'ERROR',
      enabled: type.ruleSpec?.enabled ?? true,
      asConstraint: type.ruleSpec?.asConstraint ?? false
    },
    responsibilitySpec: {
      orgUnit: type.responsibilitySpec?.orgUnit || '',
      role: type.responsibilitySpec?.role || '',
      duty: type.responsibilitySpec?.duty || '',
      parentApiName: type.responsibilitySpec?.parentApiName || ''
    },
    processSpec: {
      stage: type.processSpec?.stage || '',
      order: type.processSpec?.order ?? 1,
      owner: type.processSpec?.owner || '',
      inputs: type.processSpec?.inputs || '',
      outputs: type.processSpec?.outputs || '',
      nextApiName: type.processSpec?.nextApiName || ''
    }
  }
  dialog.value = true
}

function addProperty() {
  activeProperties.value.push({
    apiName: '',
    displayName: '',
    propertyType: 'TEXT',
    required: false,
    description: ''
  })
}

async function save() {
  if (!form.value.displayName.trim()) {
    error.value = '展示名不能为空'
    return
  }
  if (!editingId.value && !form.value.apiName.trim()) {
    error.value = '类型名不能为空'
    return
  }
  saving.value = true
  error.value = ''
  try {
    const cleaned = activeProperties.value.filter((prop) => prop.apiName.trim())
    const payload: Record<string, unknown> = {
      displayName: form.value.displayName.trim(),
      description: form.value.description.trim(),
      groupId: form.value.groupId || null
    }
    if (props.kind === 'OBJECT') {
      payload.properties = cleaned
    } else if (props.kind === 'RELATION') {
      payload.relationSpec = form.value.relationSpec
    } else if (props.kind === 'ACTION') {
      payload.actionSpec = { ...form.value.actionSpec, parameters: cleaned }
    } else if (props.kind === 'RULE') {
      payload.ruleSpec = { ...form.value.ruleSpec, appliesToTypeApiName: form.value.ruleSpec.appliesToTypeApiName || null }
    } else if (props.kind === 'RESPONSIBILITY') {
      payload.responsibilitySpec = form.value.responsibilitySpec
    } else if (props.kind === 'PROCESS') {
      payload.processSpec = form.value.processSpec
    } else {
      payload.functionSpec = { ...form.value.functionSpec, parameters: cleaned }
    }

    if (editingId.value) {
      payload.status = form.value.status
      await ontologyApi.updateType(editingId.value, payload)
    } else {
      await ontologyApi.createType(props.spaceId, {
        ...payload,
        kind: props.kind,
        apiName: form.value.apiName.trim()
      })
    }
    dialog.value = false
    await load()
    emit('changed')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '保存失败'
  } finally {
    saving.value = false
  }
}

async function remove(type: OntologyType) {
  const message =
    type.kind === 'OBJECT'
      ? `删除「${type.displayName}」会连带删除它的 ${type.instanceCount} 个实例与相关连线，确定？`
      : `确定删除「${type.displayName}」？`
  if (!window.confirm(message)) {
    return
  }
  try {
    await ontologyApi.removeType(type.id)
    await load()
    emit('changed')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '删除失败'
  }
}

const invokeDialog = ref(false)
const invokeTarget = ref<OntologyType | null>(null)
const invokeParams = ref('{}')
const invokeResult = ref('')
const invoking = ref(false)

function addEffect() {
  form.value.actionSpec.effects.push({ property: '', expression: '' })
}

function openInvoke(type: OntologyType) {
  invokeTarget.value = type
  invokeParams.value = '{}'
  invokeResult.value = ''
  invokeDialog.value = true
}

async function runInvoke() {
  if (!invokeTarget.value) {
    return
  }
  invoking.value = true
  error.value = ''
  try {
    const params = invokeParams.value.trim() ? JSON.parse(invokeParams.value) : {}
    const result = await ontologyApi.invokeFunction(invokeTarget.value.id, params)
    invokeResult.value = `${result.returnType || 'ANY'} = ${JSON.stringify(result.value)}`
  } catch (e) {
    error.value = e instanceof Error ? e.message : '调用失败'
  } finally {
    invoking.value = false
  }
}

function cardinalityText(value?: string) {
  switch (value) {
    case 'ONE_TO_ONE':
      return '一对一'
    case 'ONE_TO_MANY':
      return '一对多'
    case 'MANY_TO_ONE':
      return '多对一'
    default:
      return '多对多'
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
  align-items: center;
  gap: 8px;
}

.filter {
  width: auto;
  height: 30px;
  padding: 0 10px;
  font-size: 13px;
}

.search {
  width: 180px;
  height: 30px;
  font-size: 13px;
}

.type-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(340px, 1fr));
  gap: 12px;
}

.type-card {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
}

.type-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.type-badge {
  padding: 2px 6px;
  border-radius: 6px;
  font-size: 10px;
  font-weight: 600;
  letter-spacing: 0.04em;
}

.kind-object {
  background: var(--hue-flow-soft);
  color: var(--hue-flow);
}

.kind-relation {
  background: var(--hue-skill-soft);
  color: var(--hue-skill);
}

.kind-action {
  background: var(--hue-agent-soft);
  color: var(--hue-agent);
}

.kind-function {
  background: var(--hue-mcp-soft);
  color: var(--hue-mcp);
}

.kind-rule {
  background: var(--hue-agent-soft);
  color: var(--hue-agent);
}

.kind-responsibility {
  background: var(--hue-skill-soft);
  color: var(--hue-skill);
}

.kind-process {
  background: var(--hue-flow-soft);
  color: var(--hue-flow);
}

.rule-line {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.rule-code {
  padding: 2px 8px;
  border-radius: 6px;
  background: var(--surface-muted);
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11.5px;
  color: var(--text-muted);
  word-break: break-all;
}

.field-hint {
  margin: 6px 0 0;
  font-size: 11.5px;
  color: var(--text-subtle);
}

.rule-switches {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-top: 4px;
}

.type-title {
  display: flex;
  flex-direction: column;
  min-width: 0;
}

.type-title strong {
  font-size: 14px;
}

.api-name {
  font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
  font-size: 11px;
  color: var(--text-subtle);
}

.count {
  margin-left: auto;
  font-size: 12px;
  color: var(--text-muted);
}

.type-desc {
  margin: 0;
  font-size: 12.5px;
  color: var(--text-muted);
  line-height: 1.5;
}

.relation-line {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12.5px;
}

.relation-line code {
  padding: 2px 6px;
  border-radius: 5px;
  background: var(--surface-muted);
  font-size: 11.5px;
}

.arrow {
  color: var(--text-subtle);
}

.cardinality {
  margin-left: auto;
  font-size: 11.5px;
  color: var(--text-subtle);
}

.prop-list {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}

.prop-chip {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 999px;
  background: var(--surface-muted);
  font-size: 11.5px;
  color: var(--text-muted);
}

.prop-chip em {
  font-style: normal;
  font-size: 10px;
  color: var(--text-subtle);
}

.prop-chip .req {
  color: var(--danger);
  font-style: normal;
}

.meta-line {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 12px;
  color: var(--text-muted);
}

.type-foot {
  display: flex;
  gap: 8px;
  margin-top: auto;
  padding-top: 8px;
  border-top: 1px solid var(--border);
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

.modal-wide {
  width: min(760px, 92vw);
}

.form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 12px;
}

.sub-block {
  margin-top: 8px;
  padding-top: 12px;
  border-top: 1px solid var(--border);
}

.sub-title {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 10px;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-muted);
}

.prop-editor {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.prop-row {
  display: grid;
  grid-template-columns: 1fr 1fr 96px auto 1fr auto;
  gap: 6px;
  align-items: center;
}

.prop-row .input,
.prop-row .select {
  height: 32px;
  font-size: 12.5px;
}

.check {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12.5px;
  color: var(--text-muted);
  white-space: nowrap;
}

.hint-block {
  padding: 12px;
  font-size: 12.5px;
  color: var(--text-subtle);
  background: var(--surface-muted);
  border-radius: var(--radius-sm);
}
.effect-row {
  display: grid;
  grid-template-columns: 1fr 1.4fr auto;
  gap: 6px;
  margin-bottom: 6px;
}

.effect-row .input {
  height: 32px;
  font-size: 12.5px;
}
</style>
