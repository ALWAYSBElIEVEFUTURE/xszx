<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import {
  dashboardApi,
  type DashboardOverview,
  type QuestionDistributionItem,
  type RecentActivityItem,
  type UserGrowthItem
} from '@/api/dashboard'

type RangeKey = '7天' | '30天' | '90天'

const rangeOptions: RangeKey[] = ['7天', '30天', '90天']
const rangeDaysMap: Record<RangeKey, number> = {
  '7天': 7,
  '30天': 30,
  '90天': 90
}

// ============================
// 统计卡片（A-D01）
// ============================
const overview = ref<DashboardOverview | null>(null)
const loadingOverview = ref(true)

function formatNumber(value: number | undefined | null): string {
  if (value === undefined || value === null) return '—'
  return value.toLocaleString('en-US')
}

const stats = computed(() => {
  const data = overview.value
  if (!data) {
    return [
      { icon: '🎓', tone: 'purple', value: '—', label: '学科数量', trend: '加载中...', down: false },
      { icon: '📚', tone: 'green', value: '—', label: '题目数量', trend: '加载中...', down: false },
      { icon: '👥', tone: 'blue', value: '—', label: '注册用户', trend: '加载中...', down: false },
      { icon: '🤖', tone: 'orange', value: '—', label: 'AI面试次数', trend: '加载中...', down: false }
    ]
  }
  const rate = data.studentGrowthRate
  const studentTrend = `${rate >= 0 ? '↑' : '↓'} ${Math.abs(rate)}% 较昨日`
  return [
    {
      icon: '🎓',
      tone: 'purple',
      value: formatNumber(data.subjectCount),
      label: '学科数量',
      trend: `↑ ${data.subjectNewCount} 新增`,
      down: false
    },
    {
      icon: '📚',
      tone: 'green',
      value: formatNumber(data.questionCount),
      label: '题目数量',
      trend: `↑ ${data.questionNewCount} 新增`,
      down: false
    },
    {
      icon: '👥',
      tone: 'blue',
      value: formatNumber(data.studentCount),
      label: '注册用户',
      trend: studentTrend,
      down: rate < 0
    },
    {
      icon: '🤖',
      tone: 'orange',
      value: formatNumber(data.interviewCount),
      label: 'AI面试次数',
      trend: `↑ ${data.interviewTodayCount} 今日`,
      down: false
    }
  ]
})

async function loadOverview() {
  loadingOverview.value = true
  try {
    overview.value = await dashboardApi.overview()
  } catch {
    overview.value = null
  } finally {
    loadingOverview.value = false
  }
}

// ============================
// 用户增长趋势（A-D02）
// ============================
const currentRange = ref<RangeKey>('7天')
const growthItems = ref<UserGrowthItem[]>([])
const loadingGrowth = ref(false)
const chartContainer = ref<HTMLDivElement | null>(null)
const chartWidth = ref(600)
const chartHeight = 240

const ML = 44
const MR = 8
const MT = 8
const MB = 28
const DRAW_W = computed(() => Math.max(chartWidth.value - ML - MR, 10))
const DRAW_H = chartHeight - MT - MB

const growthValues = computed(() => growthItems.value.map((item) => item.count))
const maxVal = computed(() => Math.max(...growthValues.value, 1) * 1.12)

function getX(index: number): number {
  const count = growthValues.value.length
  if (count <= 1) return ML + DRAW_W.value / 2
  return ML + (index * DRAW_W.value) / (count - 1)
}

function getY(value: number): number {
  return MT + DRAW_H - (value / maxVal.value) * DRAW_H
}

interface Point {
  x: number
  y: number
}

const chartPoints = computed<Point[]>(() =>
  growthValues.value.map((value, index) => ({ x: getX(index), y: getY(value) }))
)

function smoothCurvePath(points: Point[]): string {
  if (points.length === 0) return ''
  if (points.length === 1) return `M ${points[0].x} ${points[0].y}`
  let d = `M ${points[0].x} ${points[0].y}`
  for (let i = 0; i < points.length - 1; i++) {
    const p0 = i > 0 ? points[i - 1] : points[i]
    const p1 = points[i]
    const p2 = points[i + 1]
    const p3 = i + 2 < points.length ? points[i + 2] : points[i + 1]
    const cp1x = p1.x + (p2.x - p0.x) / 6
    const cp1y = p1.y + (p2.y - p0.y) / 6
    const cp2x = p2.x - (p3.x - p1.x) / 6
    const cp2y = p2.y - (p3.y - p1.y) / 6
    d += ` C ${cp1x.toFixed(1)} ${cp1y.toFixed(1)}, ${cp2x.toFixed(1)} ${cp2y.toFixed(1)}, ${p2.x.toFixed(1)} ${p2.y.toFixed(1)}`
  }
  return d
}

const curvePath = computed(() => smoothCurvePath(chartPoints.value))

const areaPath = computed(() => {
  const points = chartPoints.value
  if (points.length === 0) return ''
  const bottomY = MT + DRAW_H
  const curve = curvePath.value
  return `M ${getX(0)} ${bottomY} ${curve.slice(1)} L ${getX(points.length - 1)} ${bottomY} Z`
})

const yTicks = computed(() => {
  const ticks: Array<{ y: number; label: string }> = []
  const count = 4
  for (let t = 0; t <= count; t++) {
    const y = MT + (DRAW_H / count) * t
    const value = maxVal.value - (maxVal.value / count) * t
    ticks.push({ y, label: String(Math.round(value)) })
  }
  return ticks
})

const xLabels = computed(() => {
  const items = growthItems.value
  if (items.length === 0) return []
  const maxLabels = 8
  const step = Math.max(1, Math.ceil(items.length / maxLabels))
  const result: Array<{ x: number; text: string }> = []
  for (let i = 0; i < items.length; i++) {
    if (i % step !== 0 && i !== items.length - 1) continue
    // 日期格式 yyyy-MM-dd，图表 X 轴展示 MM-DD
    const text = items[i].date.length >= 10 ? items[i].date.slice(5) : items[i].date
    result.push({ x: getX(i), text })
  }
  return result
})

interface DotItem {
  index: number
  x: number
  y: number
  value: number
}

const dots = computed<DotItem[]>(() =>
  growthValues.value.map((value, index) => ({
    index,
    x: chartPoints.value[index].x,
    y: chartPoints.value[index].y,
    value
  }))
)

const hoveredIndex = ref<number | null>(null)

const tooltip = computed(() => {
  if (hoveredIndex.value === null) return null
  const dot = dots.value[hoveredIndex.value]
  if (!dot) return null
  const tw = 96
  const th = 36
  let tx = dot.x - tw / 2
  let ty = dot.y - th - 18
  if (tx < 4) tx = 4
  if (tx + tw > chartWidth.value - 4) tx = chartWidth.value - tw - 4
  if (ty < 4) ty = dot.y + 18
  return {
    bgX: tx,
    bgY: ty,
    width: tw,
    height: th,
    centerX: tx + tw / 2,
    valueText: `${dot.value} 人`,
    labelText: growthItems.value[dot.index]?.date || ''
  }
})

async function loadGrowth() {
  loadingGrowth.value = true
  hoveredIndex.value = null
  try {
    growthItems.value = await dashboardApi.userGrowth(rangeDaysMap[currentRange.value])
  } catch {
    growthItems.value = []
  } finally {
    loadingGrowth.value = false
  }
}

function selectRange(range: RangeKey) {
  if (currentRange.value === range) return
  currentRange.value = range
  loadGrowth()
}

// ============================
// 题目学科分布（A-D03）
// ============================
const distribution = ref<QuestionDistributionItem[]>([])
const loadingDistribution = ref(true)
const palette = ['#667eea', '#43e97b', '#fa709a', '#fee140', '#a8edea', '#4facfe', '#f093fb']

const totalQuestions = computed(() =>
  distribution.value.reduce((sum, item) => sum + item.questionCount, 0)
)

const pieItems = computed(() => {
  const positive = distribution.value.filter((item) => item.questionCount > 0)
  if (positive.length <= 5) {
    return positive.map((item, index) => ({
      label: item.subjectName,
      value: item.questionCount,
      color: palette[index % palette.length]
    }))
  }
  const top = positive.slice(0, 4).map((item, index) => ({
    label: item.subjectName,
    value: item.questionCount,
    color: palette[index % palette.length]
  }))
  const otherTotal = positive.slice(4).reduce((sum, item) => sum + item.questionCount, 0)
  return [...top, { label: '其他', value: otherTotal, color: '#a8edea' }]
})

async function loadDistribution() {
  loadingDistribution.value = true
  try {
    distribution.value = await dashboardApi.questionDistribution()
  } catch {
    distribution.value = []
  } finally {
    loadingDistribution.value = false
  }
}

// ============================
// 最近活动（A-D04）
// ============================
const activities = ref<RecentActivityItem[]>([])
const loadingActivities = ref(true)
const avatarGradients = [
  'linear-gradient(135deg, #667eea 0%, #764ba2 100%)',
  'linear-gradient(135deg, #43e97b, #38f9d7)',
  'linear-gradient(135deg, #fa709a, #fee140)',
  'linear-gradient(135deg, #4facfe, #00f2fe)'
]

function badgeClass(action: string): string {
  if (action.includes('新增') || action.includes('创建') || action.includes('上传')) return 'badge-primary'
  if (action.includes('修改') || action.includes('更新') || action.includes('编辑')) return 'badge-warning'
  if (action.includes('删除')) return 'badge-danger'
  if (action.includes('禁用') || action.includes('启用')) return 'badge-warning'
  if (action.includes('导出')) return 'badge-success'
  if (action.includes('登录') || action.includes('登出')) return 'badge-info'
  return 'badge-info'
}

function formatRelativeTime(utcTime: string): string {
  if (!utcTime) return '-'
  const iso = utcTime.endsWith('Z') ? utcTime : `${utcTime}Z`
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return utcTime
  const diff = Date.now() - date.getTime()
  if (diff < 60_000) return '刚刚'
  if (diff < 3_600_000) return `${Math.floor(diff / 60_000)}分钟前`
  if (diff < 86_400_000) return `${Math.floor(diff / 3_600_000)}小时前`
  if (diff < 7 * 86_400_000) return `${Math.floor(diff / 86_400_000)}天前`
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}`
}

function activityDetail(item: RecentActivityItem): string {
  if (item.targetName) return item.targetName
  return item.targetType || '-'
}

async function loadActivities() {
  loadingActivities.value = true
  try {
    const result = await dashboardApi.recentActivities(1, 10)
    activities.value = result.list || []
  } catch {
    activities.value = []
  } finally {
    loadingActivities.value = false
  }
}

// ============================
// 图表尺寸自适应
// ============================
let resizeObserver: ResizeObserver | null = null

function measureContainer() {
  if (chartContainer.value) {
    const width = chartContainer.value.clientWidth
    if (width > 0) chartWidth.value = width
  }
}

onMounted(() => {
  loadOverview()
  loadGrowth()
  loadDistribution()
  loadActivities()
  measureContainer()
  if (typeof ResizeObserver !== 'undefined' && chartContainer.value) {
    resizeObserver = new ResizeObserver(measureContainer)
    resizeObserver.observe(chartContainer.value)
  }
  window.addEventListener('resize', measureContainer)
})

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  window.removeEventListener('resize', measureContainer)
})
</script>

<template>
  <div class="dashboard-page">
    <!-- 统计卡片 -->
    <div class="stats-grid">
      <div v-for="item in stats" :key="item.label" class="stat-card" :class="{ loading: loadingOverview }">
        <div class="stat-icon" :class="item.tone">{{ item.icon }}</div>
        <div class="stat-info">
          <h3>{{ item.value }}</h3>
          <p>{{ item.label }}</p>
          <div class="stat-trend" :class="item.down ? 'down' : 'up'">{{ item.trend }}</div>
        </div>
      </div>
    </div>

    <!-- 快捷操作 -->
    <div class="quick-actions">
      <router-link to="/routes" class="btn btn-primary">🗺️ 管理学习路线</router-link>
      <router-link :to="{ path: '/routes', query: { create: '1' } }" class="btn btn-secondary">
        ➕ 创建新路线
      </router-link>
      <router-link to="/courses" class="btn btn-secondary">🎬 B站课程库</router-link>
    </div>

    <!-- 图表区域 -->
    <div class="chart-row">
      <div class="chart-card">
        <div class="card-header">
          <h3 class="card-title">用户增长趋势</h3>
          <div class="chart-filter">
            <button
              v-for="range in rangeOptions"
              :key="range"
              type="button"
              class="filter-btn"
              :class="{ active: currentRange === range }"
              @click="selectRange(range)"
            >
              📅 {{ range }}
            </button>
          </div>
        </div>
        <div class="chart-body">
          <div ref="chartContainer" class="line-chart-container">
            <div v-if="loadingGrowth" class="chart-empty">加载中...</div>
            <div v-else-if="growthItems.length === 0" class="chart-empty">暂无用户增长数据</div>
            <svg
              v-else
              :key="currentRange"
              class="line-chart-svg"
              :viewBox="`0 0 ${chartWidth} ${chartHeight}`"
              :width="chartWidth"
              :height="chartHeight"
              preserveAspectRatio="none"
            >
              <defs>
                <linearGradient id="areaGradient" x1="0" y1="0" x2="0" y2="1">
                  <stop offset="0%" stop-color="#667eea" stop-opacity="0.25" />
                  <stop offset="100%" stop-color="#667eea" stop-opacity="0.01" />
                </linearGradient>
                <linearGradient id="lineGradient" x1="0" y1="0" x2="1" y2="0">
                  <stop offset="0%" stop-color="#667eea" />
                  <stop offset="100%" stop-color="#764ba2" />
                </linearGradient>
              </defs>

              <!-- Y轴网格线与刻度 -->
              <g v-for="tick in yTicks" :key="tick.y">
                <line
                  :x1="ML"
                  :y1="tick.y"
                  :x2="chartWidth - MR"
                  :y2="tick.y"
                  stroke="#f0f0f0"
                  stroke-width="1"
                />
                <text
                  :x="ML - 6"
                  :y="tick.y + 4"
                  text-anchor="end"
                  fill="#909399"
                  font-size="11"
                  font-family="'PingFang SC','Microsoft YaHei',sans-serif"
                >
                  {{ tick.label }}
                </text>
              </g>

              <!-- 面积填充与曲线 -->
              <path :d="areaPath" fill="url(#areaGradient)" />
              <path
                class="curve-path"
                :d="curvePath"
                fill="none"
                stroke="url(#lineGradient)"
                stroke-width="2.8"
                stroke-linecap="round"
                stroke-linejoin="round"
              />

              <!-- X轴标签 -->
              <text
                v-for="(label, index) in xLabels"
                :key="`x-${index}`"
                :x="label.x"
                :y="chartHeight - 4"
                text-anchor="middle"
                fill="#909399"
                font-size="11"
                font-family="'PingFang SC','Microsoft YaHei',sans-serif"
              >
                {{ label.text }}
              </text>

              <!-- 数据点 -->
              <g v-for="dot in dots" :key="dot.index">
                <circle
                  :cx="dot.x"
                  :cy="dot.y"
                  :r="14"
                  fill="transparent"
                  style="cursor: pointer"
                  @mouseenter="hoveredIndex = dot.index"
                  @mouseleave="hoveredIndex = null"
                />
                <circle
                  :cx="dot.x"
                  :cy="dot.y"
                  :r="hoveredIndex === dot.index ? 7 : 4"
                  :fill="hoveredIndex === dot.index ? '#764ba2' : '#667eea'"
                  stroke="#ffffff"
                  stroke-width="2"
                  style="pointer-events: none; transition: r 0.15s ease"
                />
                <text
                  v-if="currentRange === '7天'"
                  :x="dot.x"
                  :y="dot.y - 14"
                  text-anchor="middle"
                  fill="#606266"
                  font-size="11"
                  font-family="'PingFang SC','Microsoft YaHei',sans-serif"
                  style="pointer-events: none"
                >
                  {{ dot.value }}
                </text>
              </g>

              <!-- 悬浮提示 -->
              <template v-if="tooltip">
                <rect
                  :x="tooltip.bgX"
                  :y="tooltip.bgY"
                  :width="tooltip.width"
                  :height="tooltip.height"
                  rx="6"
                  fill="#1d1e2c"
                  opacity="0.95"
                  style="pointer-events: none"
                />
                <text
                  :x="tooltip.centerX"
                  :y="tooltip.bgY + 17"
                  fill="#ffffff"
                  font-size="13"
                  font-weight="600"
                  text-anchor="middle"
                  style="pointer-events: none"
                >
                  {{ tooltip.valueText }}
                </text>
                <text
                  :x="tooltip.centerX"
                  :y="tooltip.bgY + 30"
                  fill="rgba(255,255,255,0.7)"
                  font-size="10"
                  text-anchor="middle"
                  style="pointer-events: none"
                >
                  {{ tooltip.labelText }}
                </text>
              </template>
            </svg>
          </div>
        </div>
      </div>

      <div class="chart-card">
        <div class="card-header">
          <h3 class="card-title">题目学科分布</h3>
        </div>
        <div class="chart-body">
          <div v-if="loadingDistribution" class="chart-empty">加载中...</div>
          <div v-else-if="totalQuestions === 0" class="chart-empty">暂无题目数据</div>
          <div v-else class="pie-chart">
            <div v-for="item in pieItems" :key="item.label" class="pie-item">
              <div class="pie-color" :style="{ background: item.color }"></div>
              <span class="pie-label">{{ item.label }}</span>
              <span class="pie-value">{{ item.value }}</span>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 最近活动 -->
    <div class="card">
      <div class="card-header">
        <h3 class="card-title">最近活动</h3>
        <router-link to="/logs" class="btn btn-secondary btn-sm">👁️ 查看全部</router-link>
      </div>
      <div class="table-wrapper">
        <div v-if="loadingActivities" class="table-empty">加载中...</div>
        <div v-else-if="activities.length === 0" class="table-empty">暂无活动记录</div>
        <table v-else class="table">
          <thead>
            <tr>
              <th>用户</th>
              <th>操作</th>
              <th>详情</th>
              <th>时间</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(item, index) in activities" :key="item.id">
              <td>
                <div class="activity-user">
                  <div
                    class="user-avatar small"
                    :style="{ background: avatarGradients[index % avatarGradients.length] }"
                  >
                    {{ (item.username || '?').charAt(0) }}
                  </div>
                  <span>{{ item.username }}</span>
                </div>
              </td>
              <td><span class="badge" :class="badgeClass(item.action)">{{ item.action }}</span></td>
              <td>{{ activityDetail(item) }}</td>
              <td>{{ formatRelativeTime(item.createdAt) }}</td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>
  </div>
</template>

<style scoped>
.dashboard-page {
  color: #303133;
}

/* 统计卡片 */
.stats-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 20px;
  margin-bottom: 24px;
}

.stat-card {
  background: white;
  border-radius: 12px;
  padding: 24px;
  display: flex;
  align-items: center;
  gap: 16px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.stat-icon {
  width: 56px;
  height: 56px;
  border-radius: 14px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 28px;
}

.stat-icon.blue {
  background: rgba(64, 158, 255, 0.1);
}

.stat-icon.green {
  background: rgba(103, 194, 58, 0.1);
}

.stat-icon.orange {
  background: rgba(230, 162, 60, 0.1);
}

.stat-icon.purple {
  background: rgba(114, 69, 209, 0.1);
}

.stat-info h3 {
  font-size: 28px;
  font-weight: 700;
  color: #303133;
  margin-bottom: 4px;
}

.stat-info p {
  font-size: 13px;
  color: #909399;
}

.stat-trend {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  margin-top: 4px;
}

.stat-trend.up {
  color: #67c23a;
}

.stat-trend.down {
  color: #f56c6c;
}

/* 快捷操作 */
.quick-actions {
  display: flex;
  gap: 12px;
  margin-bottom: 20px;
  flex-wrap: wrap;
}

.btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 8px 16px;
  font-size: 14px;
  font-weight: 500;
  border-radius: 8px;
  border: none;
  cursor: pointer;
  transition: all 0.2s;
  gap: 6px;
}

.btn-primary {
  background: linear-gradient(135deg, #409eff 0%, #337ecc 100%);
  color: white;
}

.btn-primary:hover {
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(64, 158, 255, 0.4);
}

.btn-secondary {
  background: #f5f7fa;
  color: #606266;
  border: 1px solid #dcdfe6;
}

.btn-secondary:hover {
  color: #409eff;
  border-color: #409eff;
}

.btn-sm {
  padding: 6px 12px;
  font-size: 12px;
}

/* 图表区域 */
.chart-row {
  display: grid;
  grid-template-columns: 2fr 1fr;
  gap: 20px;
  margin-bottom: 24px;
}

.chart-card {
  background: white;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  min-width: 0;
}

.card {
  background: white;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20px 24px;
  border-bottom: 1px solid #e4e7ed;
}

.card-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
}

.chart-filter {
  display: flex;
  gap: 8px;
}

.filter-btn {
  padding: 6px 12px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: white;
  font-size: 12px;
  color: #606266;
  cursor: pointer;
  transition: all 0.2s;
}

.filter-btn:hover {
  border-color: #409eff;
  color: #409eff;
}

.filter-btn.active {
  background: #409eff;
  border-color: #409eff;
  color: white;
}

.chart-body {
  padding: 24px;
}

.chart-body:has(.line-chart-container) {
  padding: 12px 8px 8px 8px;
}

.line-chart-container {
  width: 100%;
  height: 240px;
  position: relative;
}

.line-chart-svg {
  display: block;
}

.chart-empty {
  height: 240px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #909399;
  font-size: 13px;
  padding: 24px;
}

.curve-path {
  animation: drawCurve 0.9s ease forwards;
}

@keyframes drawCurve {
  from {
    stroke-dasharray: 1500;
    stroke-dashoffset: 1500;
  }
  to {
    stroke-dasharray: 1500;
    stroke-dashoffset: 0;
  }
}

/* 学科分布列表 */
.pie-chart {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.pie-item {
  display: flex;
  align-items: center;
  gap: 12px;
}

.pie-color {
  width: 16px;
  height: 16px;
  border-radius: 4px;
}

.pie-label {
  flex: 1;
  font-size: 14px;
  color: #606266;
}

.pie-value {
  font-size: 14px;
  font-weight: 600;
  color: #303133;
}

/* 最近活动表格 */
.table-wrapper {
  padding: 0 24px;
}

.table {
  width: 100%;
  border-collapse: collapse;
}

.table th,
.table td {
  padding: 16px 0;
  text-align: center;
  border-bottom: 1px solid #e4e7ed;
  font-size: 14px;
}

.table th {
  font-size: 14px;
  font-weight: 600;
  color: #909399;
  text-align: center;
}

.table tbody tr:hover {
  background: #f5f7fa;
}

.table-empty {
  padding: 48px 0;
  text-align: center;
  color: #909399;
  font-size: 13px;
}

.activity-user {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

.user-avatar {
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
  font-weight: 600;
  font-size: 12px;
}

.user-avatar.small {
  width: 32px;
  height: 32px;
}

.badge {
  display: inline-block;
  padding: 4px 10px;
  border-radius: 12px;
  font-size: 12px;
  font-weight: 500;
}

.badge-primary {
  background: rgba(64, 158, 255, 0.1);
  color: #409eff;
}

.badge-success {
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
}

.badge-warning {
  background: rgba(230, 162, 60, 0.1);
  color: #e6a23c;
}

.badge-danger {
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
}

.badge-info {
  background: rgba(144, 147, 153, 0.1);
  color: #909399;
}

@media (max-width: 1200px) {
  .stats-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .chart-row {
    grid-template-columns: 1fr;
  }
}

@media (max-width: 768px) {
  .stats-grid {
    grid-template-columns: 1fr;
  }
}
</style>
