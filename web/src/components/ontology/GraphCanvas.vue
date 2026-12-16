<template>
  <div ref="root" class="graph-canvas">
    <svg :viewBox="`0 0 ${WIDTH} ${HEIGHT}`" role="img" aria-label="本体图谱视图">
      <defs>
        <marker
          id="gc-arrow"
          viewBox="0 0 8 8"
          refX="7"
          refY="4"
          markerWidth="8"
          markerHeight="8"
          markerUnits="userSpaceOnUse"
          orient="auto"
        >
          <path d="M1 1 L7 4 L1 7 Z" fill="var(--text-subtle)" />
        </marker>
      </defs>

      <g v-for="edge in drawnEdges" :key="edge.id">
        <line
          :x1="edge.x1"
          :y1="edge.y1"
          :x2="edge.x2"
          :y2="edge.y2"
          class="edge-line"
          marker-end="url(#gc-arrow)"
        />
        <text v-if="edge.label" :x="edge.mx" :y="edge.my" class="edge-label">{{ edge.label }}</text>
      </g>

      <g
        v-for="node in drawnNodes"
        :key="node.id"
        class="node-group"
        @click="emit('select', node.id)"
      >
        <circle
          :cx="node.x"
          :cy="node.y"
          :r="node.hop === 0 ? 26 : 20"
          :class="['node-circle', { active: node.id === selectedId, seed: node.hop === 0 }]"
          :style="{ fill: node.color }"
        />
        <text :x="node.x" :y="node.y + 4" class="node-initial" text-anchor="middle">
          {{ node.initial }}
        </text>
        <text :x="node.x" :y="node.y + (node.hop === 0 ? 42 : 34)" class="node-label" text-anchor="middle">
          {{ node.label }}
        </text>
      </g>
    </svg>
    <div v-if="!slice.nodes.length" class="canvas-empty">选中一个实例，沿关系展开它的邻域。</div>
    <div v-else-if="slice.truncated" class="canvas-note">节点数达到上限，已截断显示。</div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import type { GraphNode, GraphSlice } from '@/api/ontology'

const WIDTH = 460
const HEIGHT = 340
const CENTER = { x: WIDTH / 2, y: HEIGHT / 2 }
const RADIUS = [0, 100, 150]

const props = defineProps<{ slice: GraphSlice; selectedId?: string }>()
const emit = defineEmits<{ select: [string] }>()

const palette = [
  'var(--hue-flow)',
  'var(--hue-skill)',
  'var(--hue-agent)',
  'var(--hue-mcp)',
  'var(--hue-plugin)'
]

const typeColor = computed(() => {
  const map = new Map<string, string>()
  let index = 0
  props.slice.nodes.forEach((node) => {
    const key = node.typeId || node.typeApiName || 'unknown'
    if (!map.has(key)) {
      map.set(key, palette[index % palette.length])
      index += 1
    }
  })
  return map
})

const drawnNodes = computed(() => {
  const byHop = new Map<number, GraphNode[]>()
  props.slice.nodes.forEach((node) => {
    const hop = Math.min(node.hop, 2)
    const list = byHop.get(hop) || []
    list.push(node)
    byHop.set(hop, list)
  })

  const result: {
    id: string
    x: number
    y: number
    hop: number
    label: string
    initial: string
    color: string
  }[] = []

  byHop.forEach((nodes, hop) => {
    if (hop === 0) {
      nodes.forEach((node, index) => {
        // 种子可能多个，围绕中心小角度铺开，避免完全重叠
        const offset = nodes.length === 1 ? 0 : (index - (nodes.length - 1) / 2) * 74
        result.push({
          id: node.id,
          x: CENTER.x + offset,
          y: CENTER.y,
          hop,
          label: shorten(node.title),
          initial: (node.title || '?').slice(0, 1).toUpperCase(),
          color: typeColor.value.get(node.typeId || node.typeApiName || 'unknown') || palette[0]
        })
      })
      return
    }
    const radius = RADIUS[hop] || RADIUS[2]
    const count = nodes.length
    nodes.forEach((node, index) => {
      const angle = (index / Math.max(1, count)) * Math.PI * 2 + (hop === 2 ? 0.24 : 0)
      result.push({
        id: node.id,
        x: CENTER.x + Math.cos(angle) * radius,
        y: CENTER.y + Math.sin(angle) * radius * 0.82,
        hop,
        label: shorten(node.title),
        initial: (node.title || '?').slice(0, 1).toUpperCase(),
        color: typeColor.value.get(node.typeId || node.typeApiName || 'unknown') || palette[0]
      })
    })
  })

  return result
})

const positionMap = computed(() => {
  const map = new Map<string, { x: number; y: number }>()
  drawnNodes.value.forEach((node) => map.set(node.id, { x: node.x, y: node.y }))
  return map
})

const drawnEdges = computed(() => {
  const result: {
    id: string
    x1: number
    y1: number
    x2: number
    y2: number
    mx: number
    my: number
    label: string
  }[] = []

  props.slice.edges.forEach((edge) => {
    const from = positionMap.value.get(edge.fromId)
    const to = positionMap.value.get(edge.toId)
    if (!from || !to) {
      return
    }
    const dx = to.x - from.x
    const dy = to.y - from.y
    const length = Math.hypot(dx, dy) || 1
    const ux = dx / length
    const uy = dy / length
    // 缩到圆边缘，箭头才能贴着节点
    const padFrom = 26
    const padTo = 24
    result.push({
      id: edge.id,
      x1: from.x + ux * padFrom,
      y1: from.y + uy * padFrom,
      x2: to.x - ux * padTo,
      y2: to.y - uy * padTo,
      mx: (from.x + to.x) / 2,
      my: (from.y + to.y) / 2 - 4,
      label: shorten(edge.relationDisplayName || '', 6)
    })
  })

  return result
})

function shorten(value: string, max = 10) {
  if (!value) {
    return ''
  }
  return value.length <= max ? value : `${value.slice(0, max)}…`
}
</script>

<style scoped>
.graph-canvas {
  position: relative;
  width: 100%;
  border: 1px solid var(--border);
  border-radius: var(--radius);
  background: var(--surface);
  overflow: hidden;
}

.graph-canvas svg {
  display: block;
  width: 100%;
  height: auto;
}

.edge-line {
  stroke: var(--border-strong);
  stroke-width: 1.2;
}

.edge-label {
  font-size: 10px;
  fill: var(--text-subtle);
  text-anchor: middle;
}

.node-group {
  cursor: pointer;
}

.node-circle {
  stroke: var(--surface);
  stroke-width: 2;
  opacity: 0.92;
  transition: opacity 0.15s;
}

.node-circle.seed {
  stroke: var(--primary);
  stroke-width: 2.5;
}

.node-circle.active {
  opacity: 1;
  stroke: var(--primary);
  stroke-width: 3;
}

.node-initial {
  font-size: 13px;
  font-weight: 600;
  fill: #fff;
  pointer-events: none;
}

.node-label {
  font-size: 11px;
  fill: var(--text-muted);
  pointer-events: none;
}

.canvas-empty {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  color: var(--text-subtle);
}

.canvas-note {
  position: absolute;
  right: 10px;
  bottom: 8px;
  font-size: 11px;
  color: var(--text-subtle);
}
</style>
