/**
 * 工作流节点注册表。
 *
 * <p>每个节点用一个定义描述：所属分组、视觉标识、配置字段与默认值。
 * 配置面板由字段 schema 驱动渲染，新增节点只需在此登记，不再改动编辑器模板。
 */

export type NodeFieldType =
  | 'text'
  | 'textarea'
  | 'number'
  | 'select'
  | 'switch'
  | 'kb-multi'
  | 'mcp-server'
  | 'mcp-server-multi'
  | 'mcp-tool'
  | 'plugin'
  | 'workflow-app'
  | 'skill-multi'
  | 'json'
  | 'list'

export interface ListSubField {
  key: string
  label: string
  type: 'text' | 'textarea' | 'select'
  options?: { label: string; value: string }[]
  placeholder?: string
  width?: number
}

export interface NodeField {
  key: string
  label: string
  type: NodeFieldType
  placeholder?: string
  help?: string
  rows?: number
  options?: { label: string; value: string }[]
  /** mcp-tool 需要知道用哪个服务器来列举工具 */
  dependsOn?: string
  /** list 类型的子字段定义 */
  fields?: ListSubField[]
  /** list 新增一行的默认值 */
  blank?: Record<string, string>
}

export interface NodeDef {
  type: string
  label: string
  group: string
  color: string
  icon: string
  desc: string
  fields: NodeField[]
  defaults: Record<string, any>
  /** boolean：true/false 双分支；custom：按配置项动态生成分支 */
  branch?: 'boolean' | 'custom'
}

export const NODE_GROUPS = ['基础', 'AI', '知识库', '图谱', '逻辑', '工具'] as const

const OPERATORS = [
  { label: '包含', value: 'contains' },
  { label: '等于', value: 'equals' },
  { label: '不等于', value: 'notEquals' },
  { label: '非空', value: 'notEmpty' },
  { label: '为空', value: 'isEmpty' },
  { label: '大于', value: 'greaterThan' },
  { label: '小于', value: 'lessThan' },
  { label: '开头是', value: 'startsWith' },
  { label: '结尾是', value: 'endsWith' }
]

export const NODE_DEFS: NodeDef[] = [
  {
    type: 'START',
    label: '流程开始',
    group: '基础',
    color: 'var(--node-basic)',
    icon: '始',
    desc: '接收用户输入，作为整个流程的入口',
    fields: [
      {
        key: 'description',
        label: '输入说明',
        type: 'text',
        placeholder: '例如：用户的问题'
      }
    ],
    defaults: { description: '用户输入' }
  },
  {
    type: 'TEXT',
    label: '文本拼接',
    group: '基础',
    color: 'var(--node-basic)',
    icon: '文',
    desc: '用模板把多个变量拼成一段文本',
    fields: [
      {
        key: 'template',
        label: '模板',
        type: 'textarea',
        rows: 5,
        placeholder: '{{input}}\n参考资料：{{kb-1.text}}'
      }
    ],
    defaults: { template: '{{input}}' }
  },
  {
    type: 'ANSWER',
    label: '指定回复',
    group: '基础',
    color: 'var(--node-basic)',
    icon: '答',
    desc: '直接输出最终答案，作为流程结果',
    fields: [
      {
        key: 'template',
        label: '回复内容',
        type: 'textarea',
        rows: 5,
        placeholder: '{{llm-1.text}}'
      }
    ],
    defaults: { template: '{{input}}' }
  },
  {
    type: 'COMMENT',
    label: '注释',
    group: '基础',
    color: 'var(--node-basic)',
    icon: '注',
    desc: '画布上的说明文字，不参与执行',
    fields: [
      { key: 'text', label: '注释内容', type: 'textarea', rows: 4, placeholder: '这里说明这段流程的用途' }
    ],
    defaults: { text: '说明' }
  },
  {
    type: 'LLM',
    label: 'AI 对话',
    group: 'AI',
    color: 'var(--node-ai)',
    icon: 'AI',
    desc: '调用模型生成回答，可结合前序节点输出',
    fields: [
      { key: 'systemPrompt', label: '系统提示词', type: 'textarea', rows: 4, placeholder: '你是一名售后助手' },
      {
        key: 'prompt',
        label: '用户提示',
        type: 'textarea',
        rows: 5,
        placeholder: '问题：{{input}}\n资料：{{kb-1.text}}',
        help: '用 {{节点ID.text}} 引用前序节点的输出'
      }
    ],
    defaults: { systemPrompt: '', prompt: '{{input}}' }
  },
  {
    type: 'QUERY_EXTENSION',
    label: '问题优化',
    group: 'AI',
    color: 'var(--node-ai)',
    icon: '优',
    desc: '把用户问题改写成更利于检索的表述',
    fields: [
      { key: 'query', label: '原始问题', type: 'textarea', rows: 3, placeholder: '{{input}}' },
      { key: 'count', label: '改写条数', type: 'number', placeholder: '2' }
    ],
    defaults: { query: '{{input}}', count: 2 }
  },
  {
    type: 'CLASSIFY',
    label: '分类器',
    group: 'AI',
    color: 'var(--node-ai)',
    icon: '分',
    desc: '把输入归入预设类别，并按类别走不同分支',
    branch: 'custom',
    fields: [
      { key: 'query', label: '待分类内容', type: 'textarea', rows: 3, placeholder: '{{input}}' },
      {
        key: 'categories',
        label: '类别',
        type: 'list',
        fields: [
          { key: 'id', label: 'ID', type: 'text', placeholder: 'refund', width: 110 },
          { key: 'label', label: '名称', type: 'text', placeholder: '退款', width: 110 },
          { key: 'description', label: '说明', type: 'text', placeholder: '涉及退款、退货' }
        ],
        blank: { id: 'c1', label: '类别一', description: '' },
        help: '每个类别会生成一个出边句柄，连到对应处理节点'
      }
    ],
    defaults: {
      query: '{{input}}',
      categories: [
        { id: 'c1', label: '类别一', description: '' },
        { id: 'c2', label: '类别二', description: '' }
      ]
    }
  },
  {
    type: 'EXTRACT',
    label: '内容提取',
    group: 'AI',
    color: 'var(--node-ai)',
    icon: '提',
    desc: '从文本中抽取结构化字段，输出 JSON',
    fields: [
      { key: 'source', label: '文本来源', type: 'textarea', rows: 4, placeholder: '{{input}}' },
      {
        key: 'fields',
        label: '要提取的字段',
        type: 'text',
        placeholder: '订单号, 金额, 退款原因',
        help: '用英文逗号分隔字段名'
      }
    ],
    defaults: { source: '{{input}}', fields: '' }
  },
  {
    type: 'KB_SEARCH',
    label: '知识库搜索',
    group: '知识库',
    color: 'var(--node-kb)',
    icon: '检',
    desc: '在绑定的知识库中做向量检索',
    fields: [
      { key: 'kbIds', label: '知识库', type: 'kb-multi' },
      { key: 'topK', label: '召回条数', type: 'number', placeholder: '5' },
      { key: 'query', label: '检索语句', type: 'text', placeholder: '{{input}}' }
    ],
    defaults: { kbIds: [], topK: 5, query: '{{input}}' }
  },
  {
    type: 'KB_CONCAT',
    label: '知识库合并',
    group: '知识库',
    color: 'var(--node-kb)',
    icon: '并',
    desc: '把多次检索结果合并成一段参考资料',
    fields: [
      {
        key: 'template',
        label: '合并模板',
        type: 'textarea',
        rows: 4,
        placeholder: '{{kb-1.text}}\n{{kb-2.text}}'
      }
    ],
    defaults: { template: '' }
  },
  {
    type: 'READ_FILE',
    label: '读取文件',
    group: '知识库',
    color: 'var(--node-kb)',
    icon: '读',
    desc: '读取已上传文件的文本内容',
    fields: [
      { key: 'fileId', label: '文件 ID', type: 'text', placeholder: '上传文件后返回的 fileId' },
      { key: 'maxChars', label: '最大字符数', type: 'number', placeholder: '4000' }
    ],
    defaults: { fileId: '', maxChars: 4000 }
  },
  {
    type: 'IF_ELSE',
    label: '判断器',
    group: '逻辑',
    color: 'var(--node-logic)',
    icon: '判',
    desc: '多条件组合判断，走 true / false 两条分支',
    branch: 'boolean',
    fields: [
      {
        key: 'logic',
        label: '条件关系',
        type: 'select',
        options: [
          { label: '同时满足（AND）', value: 'and' },
          { label: '任一满足（OR）', value: 'or' }
        ]
      },
      {
        key: 'conditions',
        label: '条件',
        type: 'list',
        fields: [
          { key: 'field', label: '字段', type: 'text', placeholder: 'llm-1.text', width: 130 },
          { key: 'operator', label: '运算符', type: 'select', options: OPERATORS, width: 110 },
          { key: 'value', label: '值', type: 'text', placeholder: '退款' }
        ],
        blank: { field: '', operator: 'contains', value: '' }
      }
    ],
    defaults: {
      logic: 'and',
      conditions: [{ field: 'input', operator: 'contains', value: '' }]
    }
  },
  {
    type: 'VARIABLE_UPDATE',
    label: '变量更新',
    group: '逻辑',
    color: 'var(--node-logic)',
    icon: '变',
    desc: '把计算结果写入变量，供后续节点引用',
    fields: [
      { key: 'name', label: '变量名', type: 'text', placeholder: 'summary' },
      {
        key: 'value',
        label: '变量值',
        type: 'textarea',
        rows: 3,
        placeholder: '{{llm-1.text}}',
        help: '写入后用 {{var.summary}} 引用'
      }
    ],
    defaults: { name: '', value: '' }
  },
  {
    type: 'GLOBAL_VARIABLE',
    label: '全局变量',
    group: '逻辑',
    color: 'var(--node-logic)',
    icon: '全',
    desc: '读取应用级变量（在应用配置里定义）',
    fields: [
      {
        key: 'name',
        label: '变量名',
        type: 'text',
        placeholder: 'brand',
        help: '对应应用配置中的 variables 键，用 {{global.brand}} 引用'
      }
    ],
    defaults: { name: '' }
  },
  {
    type: 'CODE',
    label: '代码运行',
    group: '逻辑',
    color: 'var(--node-logic)',
    icon: '码',
    desc: '在沙箱中执行脚本，用 return 返回结果',
    fields: [
      {
        key: 'code',
        label: '脚本',
        type: 'textarea',
        rows: 8,
        placeholder: 'const text = input.trim();\nreturn text.length + " 个字符";',
        help: '支持 ES5 语法，可读取 input 与 vars，必须用 return 返回'
      }
    ],
    defaults: { code: 'return input;' }
  },
  {
    type: 'LOOP',
    label: '循环',
    group: '逻辑',
    color: 'var(--node-logic)',
    icon: '循',
    desc: '对数组或文本列表逐项处理并拼接结果',
    fields: [
      {
        key: 'items',
        label: '待处理列表',
        type: 'textarea',
          rows: 3,
        placeholder: '{{input}} 或 ["a","b"]',
        help: '支持 JSON 数组，或按换行/逗号分隔的文本'
      },
      {
        key: 'template',
        label: '单项处理模板',
        type: 'textarea',
        rows: 4,
        placeholder: '- {{item}}（第 {{index}} 项）',
        help: '循环内可用 {{item}} 与 {{index}}'
      },
      { key: 'maxIterations', label: '最大次数', type: 'number', placeholder: '20' }
    ],
    defaults: { items: '{{input}}', template: '{{item}}', maxIterations: 20 }
  },
  {
    type: 'PARALLEL',
    label: '并行处理',
    group: '逻辑',
    color: 'var(--node-logic)',
    icon: '并',
    desc: '多个分支同时生成，再合并为一段结果',
    fields: [
      {
        key: 'branches',
        label: '并行分支',
        type: 'list',
        fields: [
          { key: 'name', label: '名称', type: 'text', placeholder: '要点', width: 120 },
          { key: 'systemPrompt', label: '系统提示', type: 'text', placeholder: '你是提炼助手' },
          { key: 'prompt', label: '任务', type: 'textarea', placeholder: '提炼要点：{{input}}' }
        ],
        blank: { name: '分支', systemPrompt: '', prompt: '{{input}}' }
      }
    ],
    defaults: {
      branches: [
        { name: '分支一', systemPrompt: '', prompt: '{{input}}' },
        { name: '分支二', systemPrompt: '', prompt: '{{input}}' }
      ]
    }
  },
  {
    type: 'USER_SELECT',
    label: '用户选择',
    group: '逻辑',
    color: 'var(--node-logic)',
    icon: '选',
    desc: '由运行输入决定走哪条分支',
    branch: 'custom',
    fields: [
      {
        key: 'options',
        label: '选项',
        type: 'list',
        fields: [
          { key: 'id', label: 'ID', type: 'text', placeholder: 'a', width: 110 },
          { key: 'label', label: '文案', type: 'text', placeholder: '选项 A' }
        ],
        blank: { id: 'o1', label: '选项' },
        help: '运行时把输入写成 {"selected":"a"} 即可选中对应分支'
      }
    ],
    defaults: {
      options: [
        { id: 'a', label: '选项 A' },
        { id: 'b', label: '选项 B' }
      ]
    }
  },
  {
    type: 'GRAPH_QUERY',
    label: '图谱查询',
    group: '图谱',
    color: '#0f766e',
    icon: '图',
    desc: '在本体空间里做语义检索、多跳扩展或 Text2Cypher 问图',
    fields: [
      {
        key: 'spaceId',
        label: '本体空间 ID',
        type: 'text',
        placeholder: '本体空间 id',
        help: '可复制本体建模页地址栏的 space 参数'
      },
      {
        key: 'mode',
        label: '查询模式',
        type: 'select',
        options: [
          { label: '语义检索（找实体）', value: 'search' },
          { label: '邻域扩展（找关系）', value: 'expand' },
          { label: 'Text2Cypher（问图）', value: 'cypher' }
        ]
      },
      {
        key: 'query',
        label: '查询语句',
        type: 'textarea',
        rows: 3,
        placeholder: '{{input}}',
        help: '支持变量引用，例如 {{input}} 或 {{llm-1.text}}'
      },
      { key: 'topK', label: '召回条数', type: 'number', placeholder: '5' },
      { key: 'maxHops', label: '扩展跳数', type: 'number', placeholder: '2' },
      { key: 'nodeLimit', label: '节点上限', type: 'number', placeholder: '80' }
    ],
    defaults: { spaceId: '', mode: 'expand', query: '{{input}}', topK: 5, maxHops: 2, nodeLimit: 80 }
  },
  {
    type: 'GRAPH_UPSERT',
    label: '图谱写入',
    group: '图谱',
    color: '#0f766e',
    icon: '存',
    desc: '把上游结果写成本体实例，可按需连带建一条关系',
    fields: [
      { key: 'spaceId', label: '本体空间 ID', type: 'text', placeholder: '本体空间 id' },
      { key: 'typeApiName', label: '对象类型 apiName', type: 'text', placeholder: '例如 Coupling' },
      {
        key: 'businessKey',
        label: '业务主键',
        type: 'text',
        placeholder: '{{input}}',
        help: '同类型下唯一；已存在则复用，不重复创建'
      },
      { key: 'title', label: '标题', type: 'text', placeholder: '{{input}}' },
      {
        key: 'properties',
        label: '属性（JSON）',
        type: 'json',
        rows: 4,
        placeholder: '{"material":"45#钢"}',
        help: '支持变量占位，例如 {"torque":"{{llm-1.text}}"}'
      },
      { key: 'relationApiName', label: '关系类型 apiName（选填）', type: 'text', placeholder: '例如 AdaptiveTo' },
      { key: 'targetTypeApiName', label: '目标对象类型（选填）', type: 'text', placeholder: '例如 Motor' },
      { key: 'targetBusinessKey', label: '目标业务主键（选填）', type: 'text', placeholder: '目标实例主键' }
    ],
    defaults: {
      spaceId: '',
      typeApiName: '',
      businessKey: '{{input}}',
      title: '{{input}}',
      properties: '{}',
      relationApiName: '',
      targetTypeApiName: '',
      targetBusinessKey: ''
    }
  },
  {
    type: 'TOOL',
    label: '工具调用',
    group: '工具',
    color: 'var(--node-tool)',
    icon: '具',
    desc: '调用 MCP Hub 里注册的工具',
    fields: [
      { key: 'serverId', label: 'MCP 服务器', type: 'mcp-server' },
      { key: 'toolName', label: '工具', type: 'mcp-tool', dependsOn: 'serverId' },
      {
        key: 'arguments',
        label: '参数（JSON）',
        type: 'json',
        rows: 4,
        placeholder: '{"expression":"(12+8)*3"}',
        help: '支持变量，例如 {"text":"{{input}}"}'
      }
    ],
    defaults: { serverId: '', toolName: '', arguments: '{}' }
  },
  {
    type: 'AGENT',
    label: 'Agent 推理',
    group: 'AI',
    color: '#5b4bd6',
    icon: '智',
    desc: 'ReAct 循环：模型自主选择工具、执行并回填结果',
    fields: [
      {
        key: 'systemPrompt',
        label: '系统提示词',
        type: 'textarea',
        rows: 4,
        placeholder: '你是一个严谨的助手，必要时调用工具。'
      },
      {
        key: 'message',
        label: '用户消息',
        type: 'textarea',
        rows: 3,
        placeholder: '{{input}}',
        help: '支持变量，例如 {{input}} 或 {{节点ID.text}}'
      },
      { key: 'mcpServerIds', label: '可用 MCP 服务器', type: 'mcp-server-multi' },
      { key: 'skillIds', label: '可用技能', type: 'skill-multi' },
      {
        key: 'maxSteps',
        label: '最大决策步数',
        type: 'number',
        placeholder: '6',
        help: '1-12，超过后返回部分结果并标记失败'
      }
    ],
    defaults: { systemPrompt: '', message: '{{input}}', mcpServerIds: [], skillIds: [], maxSteps: 6 }
  },
  {
    type: 'HTTP',
    label: 'HTTP 请求',
    group: '工具',
    color: 'var(--node-tool)',
    icon: 'H',
    desc: '向外部接口发起请求并取回响应',
    fields: [
      {
        key: 'method',
        label: '方法',
        type: 'select',
        options: [
          { label: 'GET', value: 'GET' },
          { label: 'POST', value: 'POST' },
          { label: 'PUT', value: 'PUT' },
          { label: 'DELETE', value: 'DELETE' }
        ]
      },
      { key: 'url', label: 'URL', type: 'text', placeholder: 'https://example.com/api' },
      { key: 'headers', label: '请求头（JSON）', type: 'json', rows: 3, placeholder: '{"Authorization":"Bearer xxx"}' },
      { key: 'body', label: '请求体（JSON）', type: 'json', rows: 4, placeholder: '{"query":"{{input}}"}' }
    ],
    defaults: { method: 'GET', url: '', headers: '', body: '' }
  },
  {
    type: 'PLUGIN',
    label: '调用插件',
    group: '工具',
    color: 'var(--node-tool)',
    icon: '插',
    desc: '调用插件市场里的 HTTP 插件，跨应用复用',
    fields: [
      { key: 'pluginId', label: '插件', type: 'plugin' },
      {
        key: 'arguments',
        label: '参数（JSON）',
        type: 'json',
        rows: 4,
        placeholder: '{"city":"{{input}}"}',
        help: '支持变量占位，例如 {"text":"{{input}}"}'
      }
    ],
    defaults: { pluginId: '', arguments: '{}' }
  },
  {
    type: 'SUBFLOW',
    label: '子流程',
    group: '工具',
    color: 'var(--node-tool)',
    icon: '子',
    desc: '调用另一个工作流，最多嵌套 3 层',
    fields: [
      { key: 'appId', label: '工作流', type: 'workflow-app' },
      {
        key: 'input',
        label: '子流程输入',
        type: 'textarea',
        rows: 3,
        placeholder: '{{input}}',
        help: '子流程的输出会作为本节点结果'
      }
    ],
    defaults: { appId: '', input: '{{input}}' }
  }
]

export function nodeDef(type: string): NodeDef | undefined {
  return NODE_DEFS.find((item) => item.type === type)
}

export function typeLabel(type: string): string {
  return nodeDef(type)?.label || type
}

export function colorOf(type: string): string {
  return nodeDef(type)?.color || 'var(--node-basic)'
}

export function iconOf(type: string): string {
  return nodeDef(type)?.icon || '?'
}

/** 新建节点：复制默认值，避免多个节点共享同一个对象引用。 */
export function createNode(type: string, index: number) {
  const def = nodeDef(type)
  return {
    id: `${type.toLowerCase().replace(/_/g, '-')}-${Date.now().toString(36)}`,
    type,
    name: def?.label || type,
    x: 140 + (index % 4) * 70,
    y: 90 + (index % 5) * 60,
    config: JSON.parse(JSON.stringify(def?.defaults || {}))
  }
}

/** 分支节点的出边句柄选项，用于连线后选择走向。 */
export function branchOptions(node: { type: string; config: Record<string, any> }) {
  if (node.type === 'IF_ELSE') {
    return [
      { label: '条件成立（true）', value: 'true' },
      { label: '条件不成立（false）', value: 'false' }
    ]
  }
  if (node.type === 'CLASSIFY') {
    return (node.config?.categories || []).map((item: any) => ({
      label: item.label || item.id,
      value: item.id
    }))
  }
  if (node.type === 'USER_SELECT') {
    return (node.config?.options || []).map((item: any) => ({
      label: item.label || item.id,
      value: item.id
    }))
  }
  return []
}
