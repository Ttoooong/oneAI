<template>
  <div class="graph-canvas">
    <div class="canvas-toolbar">
      <button class="gc-btn" title="放大" @click="zoomBy(1.2)">＋</button>
      <button class="gc-btn" title="缩小" @click="zoomBy(1 / 1.2)">－</button>
      <button class="gc-btn" title="适应画布" @click="fitView">适应</button>
      <button class="gc-btn" title="重新力导向布局" @click="relayout">重排</button>
    </div>
    <div v-if="props.slice.nodes.length" class="canvas-hint">
      滚轮缩放 · 拖拽画布平移 · 拖动节点 · 点击节点聚焦邻域
    </div>

    <svg
      ref="svgRef"
      class="graph-svg"
      :viewBox="`0 0 ${W} ${H}`"
      preserveAspectRatio="xMidYMid meet"
      @wheel.prevent="onWheel"
      @pointerdown="onBgDown"
      @pointermove="onPointerMove"
      @pointerup="onPointerUp"
      @pointerleave="onPointerUp"
    >
      <defs>
        <marker
          id="gc-arrow"
          viewBox="0 0 10 10"
          refX="9"
          refY="5"
          markerWidth="7"
          markerHeight="7"
          orient="auto-start-reverse"
          markerUnits="userSpaceOnUse"
        >
          <path d="M1 1 L9 5 L1 9 Z" fill="var(--border-strong)" />
        </marker>
        <marker
          id="gc-arrow-active"
          viewBox="0 0 10 10"
          refX="9"
          refY="5"
          markerWidth="8"
          markerHeight="8"
          orient="auto-start-reverse"
          markerUnits="userSpaceOnUse"
        >
          <path d="M1 1 L9 5 L1 9 Z" fill="var(--primary)" />
        </marker>
        <filter id="gc-shadow" x="-40%" y="-40%" width="180%" height="180%">
          <feDropShadow dx="0" dy="2" stdDeviation="3" flood-opacity="0.18" />
        </filter>
      </defs>

      <g :transform="`translate(${view.tx} ${view.ty}) scale(${view.k})`">
        <!-- 关系连线 -->
        <g v-for="edge in drawnEdges" :key="edge.id" :opacity="edge.opacity">
          <line
            :x1="edge.x1"
            :y1="edge.y1"
            :x2="edge.x2"
            :y2="edge.y2"
            class="edge-line"
            :class="{ active: edge.active }"
            :stroke-width="edge.active ? 2.2 : 1.1"
            :marker-end="edge.active ? 'url(#gc-arrow-active)' : 'url(#gc-arrow)'"
          />
        </g>

        <!-- 节点 -->
        <g
          v-for="node in drawnNodes"
          :key="node.id"
          :class="['node-group', { dim: node.dim }]"
          :transform="`translate(${node.x} ${node.y})`"
          @pointerdown.stop="onNodeDown($event, node.id)"
          @click.stop="onNodeClick(node.id)"
        >
          <circle
            v-if="node.selected || node.neighbor"
            :r="node.radius + 5"
            class="node-halo"
            :class="{ selected: node.selected }"
          />
          <circle
            :r="node.radius"
            class="node-circle"
            :class="{ selected: node.selected }"
            :fill="node.color"
            filter="url(#gc-shadow)"
          />
          <text class="node-initial" text-anchor="middle" dy="0.35em">{{ node.initial }}</text>
          <text class="node-label" text-anchor="middle" :y="node.radius + 15">{{ node.label }}</text>
          <title>{{ node.title }} · {{ node.typeDisplayName }}（{{ node.businessKey }}）</title>
        </g>

        <!-- 关系标签（置顶避免被节点遮挡） -->
        <g v-for="edge in labeledEdges" :key="`label-${edge.id}`" :opacity="edge.opacity">
          <text
            class="edge-label"
            :class="{ active: edge.active }"
            :x="edge.mx"
            :y="edge.my"
            text-anchor="middle"
          >
            {{ edge.label }}
          </text>
        </g>
      </g>
    </svg>

    <div v-if="!props.slice.nodes.length" class="canvas-empty">{{ emptyText }}</div>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import type { GraphEdge, GraphNode, GraphSlice } from '@/api/ontology'

const W = 1400
const H = 900
const CENTER = { x: W / 2, y: H / 2 }

const DEFAULT_PALETTE = [
  '#3b82f6',
  '#f59e0b',
  '#10b981',
  '#8b5cf6',
  '#ec4899',
  '#06b6d4',
  '#f97316',
  '#84cc16',
  '#6366f1',
  '#e11d48',
  '#14b8a6',
  '#a855f7',
  '#eab308',
  '#0ea5e9',
  '#fb7185',
  '#22c55e'
]

const props = withDefaults(
  defineProps<{
    slice: GraphSlice
    selectedId?: string
    typeColors?: Record<string, string>
    showEdgeLabels?: boolean
    emptyText?: string
  }>(),
  {
    selectedId: '',
    typeColors: () => ({}),
    showEdgeLabels: false,
    emptyText: '当前空间还没有对象实例，先创建实例与关系后即可看到图谱。'
  }
)

const emit = defineEmits<{ select: [string]; clear: [] }>()

const svgRef = ref<SVGSVGElement | null>(null)
const view = ref({ k: 1, tx: 0, ty: 0 })

interface PositionedNode {
  id: string
  x: number
  y: number
}

const layout = ref<Map<string, PositionedNode>>(new Map())
let layoutSeed = 7
let layoutSignature = ''

// ---------- 确定性随机数（避免刷新后布局跳动） ----------

function mulberry32(seed: number) {
  let a = seed >>> 0
  return () => {
    a |= 0
    a = (a + 0x6d2b79f5) | 0
    let t = Math.imul(a ^ (a >>> 15), 1 | a)
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

// ---------- 力导向布局（Fruchterman-Reingold） ----------

function computeLayout(nodes: GraphNode[], edges: GraphEdge[], seed: number) {
  const rand = mulberry32(seed)
  const degree = new Map<string, number>()
  nodes.forEach((node) => degree.set(node.id, 0))
  edges.forEach((edge) => {
    if (degree.has(edge.fromId)) {
      degree.set(edge.fromId, (degree.get(edge.fromId) || 0) + 1)
    }
    if (degree.has(edge.toId)) {
      degree.set(edge.toId, (degree.get(edge.toId) || 0) + 1)
    }
  })

  // 1. 按对象类型分组布置初始位置，形成天然聚类
  const types = Array.from(new Set(nodes.map((n) => n.typeApiName || 'unknown'))).sort()
  const pos = new Map<string, { x: number; y: number; vx: number; vy: number }>()
  const groupRadius = Math.min(380, 190 + types.length * 10)
  types.forEach((type, typeIndex) => {
    const angle = (typeIndex / Math.max(1, types.length)) * Math.PI * 2 - Math.PI / 2
    const gx = CENTER.x + Math.cos(angle) * groupRadius
    const gy = CENTER.y + Math.sin(angle) * groupRadius * 0.72
    const groupNodes = nodes.filter((n) => (n.typeApiName || 'unknown') === type)
    groupNodes.forEach((node, index) => {
      const a = (index / Math.max(1, groupNodes.length)) * Math.PI * 2 + rand() * 0.5
      const r = groupNodes.length === 1 ? 0 : 34 + (index % 3) * 22
      pos.set(node.id, {
        x: gx + Math.cos(a) * r + (rand() - 0.5) * 24,
        y: gy + Math.sin(a) * r * 0.85 + (rand() - 0.5) * 24,
        vx: 0,
        vy: 0
      })
    })
  })

  // 2. 迭代求解：节点斥力 + 连线引力 + 向心引力
  const ideal = 135
  const iterations = 280
  const index = new Map<string, number>()
  const list = nodes.map((node, i) => {
    index.set(node.id, i)
    const p = pos.get(node.id)!
    return { id: node.id, x: p.x, y: p.y, vx: 0, vy: 0 }
  })
  const edgePairs: [number, number][] = []
  edges.forEach((edge) => {
    const from = index.get(edge.fromId)
    const to = index.get(edge.toId)
    if (from !== undefined && to !== undefined && from !== to) {
      edgePairs.push([from, to])
    }
  })

  for (let iter = 0; iter < iterations; iter += 1) {
    const temperature = 60 * (1 - iter / iterations) + 2
    const disp = list.map(() => ({ dx: 0, dy: 0 }))

    // 节点间斥力
    for (let i = 0; i < list.length; i += 1) {
      for (let j = i + 1; j < list.length; j += 1) {
        const dx = list[i].x - list[j].x
        const dy = list[i].y - list[j].y
        const dist = Math.hypot(dx, dy) || 0.01
        if (dist > 650) {
          continue
        }
        const force = (ideal * ideal) / dist * 0.55
        const ux = dx / dist
        const uy = dy / dist
        disp[i].dx += ux * force
        disp[i].dy += uy * force
        disp[j].dx -= ux * force
        disp[j].dy -= uy * force
      }
    }

    // 关系连线引力
    edgePairs.forEach(([from, to]) => {
      const dx = list[from].x - list[to].x
      const dy = list[from].y - list[to].y
      const dist = Math.hypot(dx, dy) || 0.01
      const force = (dist * dist) / ideal * 0.22
      const ux = dx / dist
      const uy = dy / dist
      disp[from].dx -= ux * force
      disp[from].dy -= uy * force
      disp[to].dx += ux * force
      disp[to].dy += uy * force
    })

    // 向心力，防止孤立节点飘出视野
    list.forEach((node, i) => {
      disp[i].dx += (CENTER.x - node.x) * 0.015
      disp[i].dy += (CENTER.y - node.y) * 0.015
      const len = Math.hypot(disp[i].dx, disp[i].dy)
      if (len > 0) {
        const step = Math.min(len, temperature)
        node.x += (disp[i].dx / len) * step
        node.y += (disp[i].dy / len) * step
      }
      node.x = Math.max(70, Math.min(W - 70, node.x))
      node.y = Math.max(70, Math.min(H - 70, node.y))
    })
  }

  const result = new Map<string, PositionedNode>()
  list.forEach((node) => result.set(node.id, { id: node.id, x: node.x, y: node.y }))
  return result
}

function signatureOf(slice: GraphSlice) {
  return `${slice.nodes.map((n) => n.id).join(',')}|${slice.edges.map((e) => e.id).join(',')}`
}

function rebuildLayout(force: boolean) {
  const signature = signatureOf(props.slice)
  if (!force && signature === layoutSignature && layout.value.size) {
    return
  }
  layoutSignature = signature
  if (!props.slice.nodes.length) {
    layout.value = new Map()
    return
  }
  if (force) {
    layoutSeed = (layoutSeed * 1664525 + 1013904223) % 2147483647
  }
  layout.value = computeLayout(props.slice.nodes, props.slice.edges, layoutSeed)
  fitView()
}

watch(
  () => props.slice,
  () => rebuildLayout(false),
  { immediate: true }
)

// ---------- 视图缩放与平移 ----------

function nodeCount() {
  return props.slice.nodes.length
}

function boundingBox() {
  let minX = Infinity
  let maxX = -Infinity
  let minY = Infinity
  let maxY = -Infinity
  props.slice.nodes.forEach((node) => {
    const point = layout.value.get(node.id)
    if (!point) {
      return
    }
    minX = Math.min(minX, point.x)
    maxX = Math.max(maxX, point.x)
    minY = Math.min(minY, point.y)
    maxY = Math.max(maxY, point.y)
  })
  if (!Number.isFinite(minX)) {
    return { minX: 0, maxX: W, minY: 0, maxY: H }
  }
  return { minX, maxX, minY, maxY }
}

function fitView() {
  if (!nodeCount()) {
    view.value = { k: 1, tx: 0, ty: 0 }
    return
  }
  const box = boundingBox()
  const bw = Math.max(200, box.maxX - box.minX + 140)
  const bh = Math.max(160, box.maxY - box.minY + 120)
  const k = Math.min(W / bw, H / bh, 1.6)
  const cx = (box.minX + box.maxX) / 2
  const cy = (box.minY + box.maxY) / 2
  view.value = { k, tx: W / 2 - cx * k, ty: H / 2 - cy * k }
}

function zoomBy(factor: number) {
  const nextK = Math.max(0.35, Math.min(3.2, view.value.k * factor))
  const cx = W / 2
  const cy = H / 2
  const wx = (cx - view.value.tx) / view.value.k
  const wy = (cy - view.value.ty) / view.value.k
  view.value = { k: nextK, tx: cx - wx * nextK, ty: cy - wy * nextK }
}

function relayout() {
  rebuildLayout(true)
}

function svgPoint(event: PointerEvent | WheelEvent) {
  const svg = svgRef.value
  if (!svg) {
    return { x: 0, y: 0 }
  }
  const rect = svg.getBoundingClientRect()
  // 按 preserveAspectRatio="xMidYMid meet" 换算为 viewBox 坐标
  const scale = Math.min(rect.width / W, rect.height / H) || 1
  const offsetX = (rect.width - W * scale) / 2
  const offsetY = (rect.height - H * scale) / 2
  return {
    x: (event.clientX - rect.left - offsetX) / scale,
    y: (event.clientY - rect.top - offsetY) / scale
  }
}

function viewToWorld(p: { x: number; y: number }) {
  return {
    x: (p.x - view.value.tx) / view.value.k,
    y: (p.y - view.value.ty) / view.value.k
  }
}

function onWheel(event: WheelEvent) {
  const p = svgPoint(event)
  const world = viewToWorld(p)
  const factor = event.deltaY < 0 ? 1.12 : 1 / 1.12
  const nextK = Math.max(0.35, Math.min(3.2, view.value.k * factor))
  view.value = {
    k: nextK,
    tx: p.x - world.x * nextK,
    ty: p.y - world.y * nextK
  }
}

type DragState =
  | { mode: 'pan'; start: { x: number; y: number }; originTx: number; originTy: number }
  | { mode: 'node'; id: string; moved: boolean; start: { x: number; y: number } }
  | null

let drag: DragState = null

function onBgDown(event: PointerEvent) {
  if (event.button !== 0) {
    return
  }
  svgRef.value?.setPointerCapture(event.pointerId)
  drag = {
    mode: 'pan',
    start: svgPoint(event),
    originTx: view.value.tx,
    originTy: view.value.ty
  }
}

function onNodeDown(event: PointerEvent, id: string) {
  if (event.button !== 0) {
    return
  }
  svgRef.value?.setPointerCapture(event.pointerId)
  drag = { mode: 'node', id, moved: false, start: svgPoint(event) }
}

function onPointerMove(event: PointerEvent) {
  if (!drag) {
    return
  }
  const p = svgPoint(event)
  if (drag.mode === 'pan') {
    view.value = {
      ...view.value,
      tx: drag.originTx + (p.x - drag.start.x),
      ty: drag.originTy + (p.y - drag.start.y)
    }
    return
  }
  const world = viewToWorld(p)
  const current = layout.value.get(drag.id)
  if (!current) {
    return
  }
  if (Math.hypot(p.x - drag.start.x, p.y - drag.start.y) > 3) {
    drag.moved = true
  }
  const next = new Map(layout.value)
  next.set(drag.id, {
    id: drag.id,
    x: Math.max(50, Math.min(W - 50, world.x)),
    y: Math.max(50, Math.min(H - 50, world.y))
  })
  layout.value = next
  drag.start = p
}

function onPointerUp(event: PointerEvent) {
  if (drag && drag.mode === 'node' && !drag.moved) {
    emit('select', drag.id)
  }
  if (drag && drag.mode === 'pan') {
    // 拖动画布时若位移很小，视为点击空白区域，清除聚焦
    const p = svgPoint(event)
    if (Math.hypot(p.x - drag.start.x, p.y - drag.start.y) < 4) {
      emit('clear')
    }
  }
  drag = null
  if (svgRef.value?.hasPointerCapture(event.pointerId)) {
    svgRef.value.releasePointerCapture(event.pointerId)
  }
}

function onNodeClick(id: string) {
  // 节点点击已由 pointerup 统一处理（区分拖拽与点击），这里兜底键盘/触屏场景
  if (!drag) {
    emit('select', id)
  }
}

// ---------- 绘制数据 ----------

const degreeMap = computed(() => {
  const map = new Map<string, number>()
  props.slice.nodes.forEach((node) => map.set(node.id, 0))
  props.slice.edges.forEach((edge) => {
    if (map.has(edge.fromId)) {
      map.set(edge.fromId, (map.get(edge.fromId) || 0) + 1)
    }
    if (map.has(edge.toId)) {
      map.set(edge.toId, (map.get(edge.toId) || 0) + 1)
    }
  })
  return map
})

const focusId = computed(() => {
  const id = props.selectedId || ''
  if (!id) {
    return ''
  }
  return props.slice.nodes.some((node) => node.id === id) ? id : ''
})

const neighborIds = computed(() => {
  const set = new Set<string>()
  if (!focusId.value) {
    return set
  }
  props.slice.edges.forEach((edge) => {
    if (edge.fromId === focusId.value) {
      set.add(edge.toId)
    } else if (edge.toId === focusId.value) {
      set.add(edge.fromId)
    }
  })
  return set
})

function colorFor(node: GraphNode, index: number) {
  const key = node.typeApiName || node.typeId || 'unknown'
  if (props.typeColors && props.typeColors[key]) {
    return props.typeColors[key]
  }
  return DEFAULT_PALETTE[index % DEFAULT_PALETTE.length]
}

const drawnNodes = computed(() => {
  const typeIndex = new Map<string, number>()
  return props.slice.nodes
    .map((node) => {
      const point = layout.value.get(node.id) || { x: CENTER.x, y: CENTER.y }
      const key = node.typeApiName || node.typeId || 'unknown'
      if (!typeIndex.has(key)) {
        typeIndex.set(key, typeIndex.size)
      }
      const degree = degreeMap.value.get(node.id) || 0
      const radius = Math.max(14, Math.min(24, 13 + degree * 1.1))
      const selected = node.id === focusId.value
      const neighbor = neighborIds.value.has(node.id)
      const dim = Boolean(focusId.value) && !selected && !neighbor
      return {
        id: node.id,
        x: point.x,
        y: point.y,
        radius,
        color: colorFor(node, typeIndex.get(key)!),
        initial: (node.title || '?').slice(0, 1).toUpperCase(),
        label: shorten(node.title, 9),
        title: node.title,
        typeDisplayName: node.typeDisplayName,
        businessKey: node.businessKey,
        selected,
        neighbor,
        dim
      }
    })
    .sort((a, b) => {
      // 选中的节点最后绘制，保证在最上层
      if (a.selected === b.selected) {
        return a.radius - b.radius
      }
      return a.selected ? 1 : -1
    })
})

const nodeRadius = computed(() => {
  const map = new Map<string, number>()
  drawnNodes.value.forEach((node) => map.set(node.id, node.radius))
  return map
})

const drawnEdges = computed(() => {
  const list: {
    id: string
    x1: number
    y1: number
    x2: number
    y2: number
    mx: number
    my: number
    label: string
    active: boolean
    opacity: number
  }[] = []
  props.slice.edges.forEach((edge) => {
    const from = layout.value.get(edge.fromId)
    const to = layout.value.get(edge.toId)
    if (!from || !to) {
      return
    }
    const dx = to.x - from.x
    const dy = to.y - from.y
    const length = Math.hypot(dx, dy) || 1
    const ux = dx / length
    const uy = dy / length
    const fromPad = (nodeRadius.value.get(edge.fromId) || 18) + 3
    const toPad = (nodeRadius.value.get(edge.toId) || 18) + 5
    const active = Boolean(focusId.value) && (edge.fromId === focusId.value || edge.toId === focusId.value)
    const dim = Boolean(focusId.value) && !active
    list.push({
      id: edge.id,
      x1: from.x + ux * fromPad,
      y1: from.y + uy * fromPad,
      x2: to.x - ux * toPad,
      y2: to.y - uy * toPad,
      mx: (from.x + to.x) / 2,
      my: (from.y + to.y) / 2 - 5,
      label: edge.relationDisplayName || '',
      active,
      opacity: dim ? 0.12 : active ? 1 : 0.62
    })
  })
  // 高亮的关系最后绘制，覆盖在其它线之上
  return list.sort((a, b) => Number(a.active) - Number(b.active))
})

const labeledEdges = computed(() => {
  return drawnEdges.value.filter((edge) => {
    if (!edge.label) {
      return false
    }
    if (focusId.value) {
      return edge.active
    }
    return props.showEdgeLabels
  })
})

function shorten(value: string, max = 10) {
  if (!value) {
    return ''
  }
  return value.length <= max ? value : `${value.slice(0, max)}…`
}

onMounted(() => {
  if (props.slice.nodes.length) {
    rebuildLayout(false)
  }
})

onBeforeUnmount(() => {
  drag = null
})
</script>

<style scoped>
.graph-canvas {
  position: relative;
  width: 100%;
  height: 640px;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background:
    radial-gradient(circle at 1px 1px, color-mix(in srgb, var(--border) 75%, transparent) 1px, transparent 0)
      0 0 / 22px 22px,
    var(--surface);
  overflow: hidden;
}

.graph-svg {
  display: block;
  width: 100%;
  height: 100%;
  user-select: none;
  touch-action: none;
  cursor: grab;
}

.graph-svg:active {
  cursor: grabbing;
}

.canvas-toolbar {
  position: absolute;
  top: 12px;
  right: 12px;
  z-index: 2;
  display: flex;
  gap: 6px;
  padding: 4px;
  border: 1px solid var(--border);
  border-radius: 10px;
  background: color-mix(in srgb, var(--surface) 92%, transparent);
  backdrop-filter: blur(6px);
}

.gc-btn {
  min-width: 34px;
  height: 28px;
  padding: 0 9px;
  border: 1px solid transparent;
  border-radius: 7px;
  background: transparent;
  color: var(--text-muted);
  font-size: 12px;
  cursor: pointer;
  transition: background 0.15s, color 0.15s;
}

.gc-btn:hover {
  background: var(--surface-muted);
  color: var(--text);
}

.canvas-hint {
  position: absolute;
  left: 14px;
  bottom: 10px;
  z-index: 2;
  font-size: 11px;
  color: var(--text-subtle);
  pointer-events: none;
}

.edge-line {
  stroke: var(--border-strong);
  stroke-linecap: round;
  transition: stroke 0.15s, opacity 0.2s;
}

.edge-line.active {
  stroke: var(--primary);
  opacity: 0.95;
}

.edge-label {
  font-size: 11px;
  fill: var(--text-muted);
  paint-order: stroke;
  stroke: var(--surface);
  stroke-width: 3.5px;
  stroke-linejoin: round;
  pointer-events: none;
}

.edge-label.active {
  fill: var(--primary-text, var(--primary));
  font-weight: 600;
}

.node-group {
  cursor: pointer;
  transition: opacity 0.2s;
}

.node-group.dim {
  opacity: 0.18;
}

.node-circle {
  stroke: var(--surface);
  stroke-width: 2.5;
  transition: stroke 0.15s;
}

.node-circle.selected {
  stroke: var(--primary);
  stroke-width: 3.5;
}

.node-halo {
  fill: none;
  stroke: var(--primary);
  stroke-width: 1.5;
  opacity: 0.35;
}

.node-halo.selected {
  stroke-width: 2;
  opacity: 0.7;
}

.node-initial {
  font-size: 13px;
  font-weight: 700;
  fill: #fff;
  pointer-events: none;
}

.node-label {
  font-size: 11.5px;
  fill: var(--text-muted);
  paint-order: stroke;
  stroke: var(--surface);
  stroke-width: 3px;
  stroke-linejoin: round;
  pointer-events: none;
}

.canvas-empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 24px;
  text-align: center;
  font-size: 13px;
  color: var(--text-subtle);
}

@media (max-width: 900px) {
  .graph-canvas {
    height: 460px;
  }

  .canvas-hint {
    display: none;
  }
}
</style>
