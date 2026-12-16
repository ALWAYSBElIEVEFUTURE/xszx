<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import * as echarts from 'echarts'
import type { EChartsOption } from 'echarts'
import { portalApi } from '@/api/portal'
import { getDifficultyLabel } from '@/store/portalData'

interface InterviewRecord {
  id: string
  direction: string
  difficulty: string | number
  questionCount: number
  score: number
  startTime: string
  duration: number
  status: string
}

interface DimensionItem {
  name: string
  score: number
}

interface WeaknessItem {
  problem: string
  advice: string
}

interface ImprovCard {
  icon: string
  title: string
  desc: string
  to: string
}

interface QuestionReview {
  order: number
  questionText: string
  studentAnswer: string
  score: number
  feedback: string
  referencePoints: string[]
}

interface TrendInfo {
  cls: 'trend-up' | 'trend-down' | 'trend-same'
  text: string
}

const FALLBACK_RECORD: InterviewRecord = {
  id: '',
  direction: '-',
  difficulty: 'medium',
  questionCount: 0,
  score: 0,
  startTime: '',
  duration: 0,
  status: 'completed'
}

const SCORE_CIRCLE_RADIUS = 65
const SCORE_CIRCLE_CIRCUMFERENCE = 2 * Math.PI * SCORE_CIRCLE_RADIUS

const route = useRoute()
const router = useRouter()

const currentRecord = ref<InterviewRecord>({ ...FALLBACK_RECORD })
const dimensions = ref<DimensionItem[]>([])
const strengths = ref<string[]>([])
const weaknesses = ref<WeaknessItem[]>([])
const suggestions = ref<string[]>([])
const improveCards = ref<ImprovCard[]>([])
const questionReviews = ref<QuestionReview[]>([])
const trend = ref<TrendInfo | null>(null)
const overallHundred = ref(0)

const expandedReviews = ref<Record<number, boolean>>({})
const radarChartRef = ref<HTMLDivElement | null>(null)
let radarChart: echarts.ECharts | null = null

function difficultyText(value: string | number): string {
  if (typeof value === 'number') {
    if (value === 1) return '简单'
    if (value === 3) return '困难'
    return '中等'
  }
  return String(getDifficultyLabel(value) ?? value)
}

function formatScoreDiff(value: number): string {
  const rounded = Math.round(value * 10) / 10
  return Number.isInteger(rounded) ? String(rounded) : rounded.toFixed(1)
}

function mapImproveTo(title: string): string {
  if (title.includes('题目')) return '/questions'
  if (title.includes('课程')) return '/routes'
  return '/interview/config'
}

async function loadReport() {
  const rawParam = route.params.recordId
  const reportId = Array.isArray(rawParam) ? rawParam[0] : rawParam
  if (!reportId) {
    router.replace('/interview/history')
    return
  }
  try {
    const data = await portalApi.interviewReport(reportId)
    const completedAt = String(data.completedAt || '').slice(0, 16)
    currentRecord.value = {
      id: String(data.recordId ?? reportId),
      direction: data.subjectName || data.direction || '-',
      difficulty: data.difficulty || data.difficultyNum || 'medium',
      questionCount: Number(data.questionCount || 0),
      score: Number(data.averageScore ?? 0),
      startTime: completedAt,
      duration: Math.round(Number(data.durationSeconds || 0) / 60),
      status: 'completed'
    }
    overallHundred.value = Math.max(0, Math.min(100, Number(data.overallScore || 0)))
    dimensions.value = (data.dimensions || []).map((item: any) => ({
      name: item.name,
      score: Math.round(Number(item.score || 0) * 10)
    }))
    strengths.value = (data.strengths || []).map(String)
    const suggestionList = (data.suggestions || []).map(String)
    suggestions.value = suggestionList
    weaknesses.value = (data.weaknesses || []).map((item: any, index: number) => ({
      problem: String(item),
      advice: suggestionList[index] || '建议结合参考答案梳理关键要点，并整理成自己的答题框架。'
    }))
    improveCards.value = (data.improveCards || []).map((card: any) => ({
      icon: card.icon || '📝',
      title: card.title || '',
      desc: card.description || card.desc || '',
      to: mapImproveTo(String(card.title || ''))
    }))
    questionReviews.value = (data.questionReviews || []).map((item: any) => ({
      order: Number(item.order || 0),
      questionText: item.questionText || '',
      studentAnswer: item.studentAnswer || '',
      score: Number(item.score || 0),
      feedback: item.feedback || '',
      referencePoints: Array.isArray(item.referencePoints) ? item.referencePoints : []
    }))
    const deltaRaw = data.trendDelta
    if (deltaRaw !== null && deltaRaw !== undefined) {
      const diff = Number(deltaRaw) * 10
      if (diff > 0) {
        trend.value = { cls: 'trend-up', text: `↑ 较上次提升${formatScoreDiff(diff)}分` }
      } else if (diff < 0) {
        trend.value = { cls: 'trend-down', text: `↓ 较上次下降${formatScoreDiff(Math.abs(diff))}分` }
      } else {
        trend.value = { cls: 'trend-same', text: '→ 与上次持平' }
      }
    }
  } catch {
    // 加载失败时返回面试记录页
  }
}

const metaText = computed(() => {
  const record = currentRecord.value
  const time = record.startTime ? String(record.startTime).slice(0, 16) : ''
  return `${record.direction} · ${difficultyText(record.difficulty)}难度 · ${time}`
})

const totalScore = computed(() => overallHundred.value)

const circleDashOffset = computed(() => {
  return SCORE_CIRCLE_CIRCUMFERENCE * (1 - totalScore.value / 100)
})

const allReviewsExpanded = computed(() => {
  if (!questionReviews.value.length) return false
  return questionReviews.value.every(item => expandedReviews.value[item.order] === true)
})

function dimColorClass(score: number): string {
  if (score >= 88) return 'dim-green'
  if (score >= 80) return 'dim-blue'
  return 'dim-orange'
}

function scoreLevelClass(score: number): string {
  if (score >= 8) return 'level-high'
  if (score >= 6) return 'level-medium'
  return 'level-low'
}

function toggleReview(order: number): void {
  expandedReviews.value[order] = !expandedReviews.value[order]
}

function toggleAllReviews(): void {
  if (allReviewsExpanded.value) {
    expandedReviews.value = {}
    return
  }
  const next: Record<number, boolean> = {}
  questionReviews.value.forEach(item => {
    next[item.order] = true
  })
  expandedReviews.value = next
}

function goTo(path: string): void {
  router.push(path)
}

function initRadarChart(): void {
  if (!radarChartRef.value) return
  if (radarChart) {
    radarChart.dispose()
    radarChart = null
  }
  radarChart = echarts.init(radarChartRef.value)
  const option: EChartsOption = {
    tooltip: {
      trigger: 'item'
    },
    radar: {
      indicator: dimensions.value.map(item => ({ name: item.name, max: 100 })),
      radius: '62%',
      center: ['50%', '52%'],
      splitNumber: 4,
      axisName: {
        color: '#606266',
        fontSize: 13
      },
      splitLine: {
        lineStyle: {
          color: '#e4e7ed'
        }
      },
      splitArea: {
        areaStyle: {
          color: ['rgba(245, 247, 250, 0.7)', 'rgba(255, 255, 255, 0.7)']
        }
      },
      axisLine: {
        lineStyle: {
          color: '#e4e7ed'
        }
      }
    },
    series: [
      {
        name: '能力分析',
        type: 'radar',
        symbol: 'circle',
        symbolSize: 6,
        lineStyle: {
          color: '#409eff',
          width: 2
        },
        itemStyle: {
          color: '#409eff'
        },
        areaStyle: {
          color: 'rgba(64, 158, 255, 0.25)'
        },
        data: [
          {
            value: dimensions.value.map(item => item.score),
            name: '能力评分'
          }
        ]
      }
    ]
  }
  radarChart.setOption(option)
}

function handleResize(): void {
  radarChart?.resize()
}

onMounted(async () => {
  await loadReport()
  await nextTick()
  initRadarChart()
  window.addEventListener('resize', handleResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize)
  radarChart?.dispose()
  radarChart = null
})
</script>

<template>
  <div class="report-container">
    <div class="report-card">
      <div class="report-header">
        <h1>📊 AI面试评估报告</h1>
        <p>{{ metaText }}</p>
      </div>

      <!-- 总分 -->
      <div class="score-section">
        <div class="score-circle">
          <svg width="160" height="160">
            <circle class="score-circle-bg" cx="80" cy="80" :r="SCORE_CIRCLE_RADIUS" />
            <circle
              class="score-circle-fill"
              cx="80"
              cy="80"
              :r="SCORE_CIRCLE_RADIUS"
              :stroke-dasharray="SCORE_CIRCLE_CIRCUMFERENCE"
              :stroke-dashoffset="circleDashOffset"
            />
          </svg>
          <div class="score-value">
            <div class="score-number">{{ totalScore }}</div>
            <div class="score-label">综合评分</div>
          </div>
        </div>

        <div class="score-details">
          <div class="detail-item">
            <div class="detail-icon blue">📝</div>
            <div class="detail-info">
              <h4>回答准确度</h4>
              <p>88%</p>
            </div>
          </div>
          <div class="detail-item">
            <div class="detail-icon green">⏱️</div>
            <div class="detail-info">
              <h4>面试时长</h4>
              <p>{{ currentRecord.duration }}分钟</p>
            </div>
          </div>
          <div class="detail-item">
            <div class="detail-icon orange">📊</div>
            <div class="detail-info">
              <h4>答题数量</h4>
              <p>{{ currentRecord.questionCount }}题</p>
            </div>
          </div>
          <!-- 得分趋势比较 -->
          <div v-if="trend" class="detail-item">
            <div class="detail-icon trend-icon">📈</div>
            <div class="detail-info">
              <h4>相比上次</h4>
              <p><span class="score-trend" :class="trend.cls">{{ trend.text }}</span></p>
            </div>
          </div>
        </div>
      </div>

      <!-- 能力分析 -->
      <div class="radar-section">
        <div class="section-title">
          <span>🎯</span>
          <span>能力分析</span>
        </div>

        <div ref="radarChartRef" class="radar-chart"></div>

        <div class="dimension-grid">
          <div v-for="dim in dimensions" :key="dim.name" class="dimension-card">
            <div class="dimension-score" :class="dimColorClass(dim.score)">{{ dim.score }}</div>
            <div class="dimension-name">{{ dim.name }}</div>
          </div>
        </div>
      </div>

      <!-- 优缺点分析 -->
      <div class="analysis-grid">
        <div class="analysis-card strengths">
          <h3>✓ 优点</h3>
          <div class="analysis-list">
            <div v-for="(item, index) in strengths" :key="index" class="analysis-item">
              <span class="icon">✅</span>
              <span>{{ item }}</span>
            </div>
          </div>
        </div>

        <div class="analysis-card weaknesses">
          <h3>✗ 待提升</h3>
          <div class="analysis-list">
            <!-- 每条待提升项 = 问题描述 + 一句「怎么补」。不给具体阶段，也不做跨页跳转。 -->
            <div v-for="(item, index) in weaknesses" :key="index" class="weakness-wrapper">
              <div class="analysis-item">
                <span class="icon">⚠️</span>
                <span>{{ item.problem }}</span>
              </div>
              <div class="weakness-advice">{{ item.advice }}</div>
            </div>
          </div>
        </div>
      </div>

      <!-- 建议 -->
      <div class="suggestions recommendations">
        <h3>💡 改进建议</h3>
        <div class="suggestion-list">
          <div v-for="(item, index) in suggestions" :key="index" class="suggestion-item">
            <span class="icon">{{ index + 1 }}️⃣</span>
            <span>{{ item }}</span>
          </div>
        </div>
      </div>

      <!-- 能力提升建议卡片 -->
      <div class="improvement-cards">
        <div
          v-for="card in improveCards"
          :key="card.title"
          class="improvement-card"
          role="button"
          tabindex="0"
          @click="goTo(card.to)"
          @keydown.enter="goTo(card.to)"
        >
          <div class="card-icon">{{ card.icon }}</div>
          <h4>{{ card.title }}</h4>
          <p>{{ card.desc }}</p>
        </div>
      </div>
    </div>

    <!-- 逐题回顾 -->
    <div class="report-card question-review-card">
      <div class="review-header-row">
        <div class="section-title review-section-title">
          <span>📋</span>
          <span>逐题回顾</span>
        </div>
        <button class="btn-toggle-all" type="button" @click="toggleAllReviews">
          {{ allReviewsExpanded ? '全部收起' : '全部展开' }}
        </button>
      </div>

      <div class="review-list">
        <div v-for="review in questionReviews" :key="review.order" class="review-item">
          <button
            class="review-item-header"
            type="button"
            :aria-expanded="expandedReviews[review.order] === true"
            @click="toggleReview(review.order)"
          >
            <span class="review-order">{{ review.order }}</span>
            <span class="review-question">{{ review.questionText }}</span>
            <span class="review-score" :class="scoreLevelClass(review.score)">{{ review.score }}分</span>
            <span class="review-chevron">{{ expandedReviews[review.order] ? '▾' : '▸' }}</span>
          </button>
          <div v-show="expandedReviews[review.order]" class="review-body">
            <div class="review-field">
              <div class="review-field-label">你的回答</div>
              <div class="review-field-content">{{ review.studentAnswer || '未作答' }}</div>
            </div>
            <div class="review-field">
              <div class="review-field-label">AI 点评</div>
              <div class="review-field-content">{{ review.feedback }}</div>
            </div>
            <div class="review-field">
              <div class="review-field-label">参考答案要点</div>
              <div class="review-key-points">
                <span v-for="(point, pIdx) in review.referencePoints" :key="pIdx" class="review-key-point">
                  {{ point }}
                </span>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- 操作按钮 -->
    <div class="report-actions">
      <button class="btn btn-secondary" type="button" @click="goTo('/interview/history')">
        查看历史记录
      </button>
      <button class="btn btn-primary" type="button" @click="goTo('/interview/session')">
        再来一次
      </button>
    </div>

    <!-- 额外操作按钮（设计 B6 明确不提供下载/分享） -->
    <div class="report-actions-extra">
      <router-link to="/interview/history" class="btn-action">
        <span class="action-icon">📋</span>
        查看面试回放
      </router-link>
    </div>
  </div>
</template>

<style scoped>
.report-container {
  max-width: 800px;
  margin: 0 auto;
  padding: 40px 20px;
}

.report-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-md);
  padding: 40px;
  margin-bottom: 24px;
}

.report-header {
  text-align: center;
  padding-bottom: 32px;
  border-bottom: 1px solid var(--border-light);
  margin-bottom: 32px;
}

.report-header h1 {
  font-size: 24px;
  font-weight: 700;
  margin-bottom: 8px;
}

.report-header p {
  color: var(--text-secondary);
}

/* 总分展示 */
.score-section {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 60px;
  margin-bottom: 40px;
}

.score-circle {
  position: relative;
  width: 160px;
  height: 160px;
}

.score-circle svg {
  transform: rotate(-90deg);
}

.score-circle-bg {
  fill: none;
  stroke: var(--border-light);
  stroke-width: 10;
}

.score-circle-fill {
  fill: none;
  stroke: var(--primary-color);
  stroke-width: 10;
  stroke-linecap: round;
  transition: stroke-dashoffset 1s ease;
}

.score-value {
  position: absolute;
  top: 50%;
  left: 50%;
  transform: translate(-50%, -50%);
  text-align: center;
}

.score-number {
  font-size: 48px;
  font-weight: 700;
  color: var(--primary-color);
}

.score-label {
  font-size: 14px;
  color: var(--text-secondary);
}

.score-details {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-item {
  display: flex;
  align-items: center;
  gap: 12px;
}

.detail-icon {
  width: 40px;
  height: 40px;
  border-radius: 10px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.detail-icon.blue { background: rgba(64, 158, 255, 0.1); }
.detail-icon.green { background: rgba(103, 194, 58, 0.1); }
.detail-icon.orange { background: rgba(230, 162, 60, 0.1); }
.detail-icon.trend-icon { background: rgba(230, 162, 60, 0.1); }

.detail-info h4 {
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 2px;
}

.detail-info p {
  font-size: 13px;
  color: var(--text-secondary);
}

/* 能力雷达图 */
.radar-section {
  margin-bottom: 32px;
}

.section-title {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 24px;
}

.radar-chart {
  width: 100%;
  max-width: 420px;
  height: 340px;
  margin: 0 auto;
  display: block;
}

.dimension-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  margin-top: 16px;
}

.dimension-card {
  text-align: center;
  padding: 16px;
  background: var(--bg-color);
  border-radius: 8px;
}

.dimension-score {
  font-size: 24px;
  font-weight: 700;
}

.dimension-score.dim-green { color: var(--success-color); }
.dimension-score.dim-blue { color: var(--primary-color); }
.dimension-score.dim-orange { color: var(--warning-color); }

.dimension-name {
  font-size: 13px;
  color: var(--text-secondary);
}

/* 优缺点分析 */
.analysis-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 24px;
}

.analysis-card {
  padding: 24px;
  border-radius: var(--radius-md);
}

.analysis-card.strengths {
  background: rgba(103, 194, 58, 0.1);
  border: 1px solid rgba(103, 194, 58, 0.2);
}

.analysis-card.weaknesses {
  background: rgba(245, 108, 108, 0.1);
  border: 1px solid rgba(245, 108, 108, 0.2);
}

.analysis-card h3 {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  margin-bottom: 16px;
}

.analysis-card.strengths h3 { color: var(--success-color); }
.analysis-card.weaknesses h3 { color: var(--danger-color); }

.analysis-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.analysis-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  font-size: 14px;
  line-height: 1.6;
  color: var(--text-regular);
}

.analysis-item .icon {
  flex-shrink: 0;
  margin-top: 2px;
}

/* 待提升项：问题描述 + 一句指导性建议 */
.weakness-wrapper {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.weakness-advice {
  margin-left: 24px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--text-secondary);
}

/* 建议 */
.suggestions {
  background: rgba(64, 158, 255, 0.1);
  border: 1px solid rgba(64, 158, 255, 0.2);
  border-radius: var(--radius-md);
  padding: 24px;
}

.suggestions.recommendations {
  margin-top: 24px;
}

.suggestions h3 {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  color: var(--primary-color);
  margin-bottom: 16px;
}

.suggestion-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.suggestion-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  font-size: 14px;
  line-height: 1.6;
  color: var(--text-regular);
}

/* 能力提升建议卡片 */
.improvement-cards {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  margin-top: 24px;
}

.improvement-card {
  background: white;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  padding: 20px;
  text-align: center;
  transition: all 0.2s ease;
  cursor: pointer;
}

.improvement-card:hover {
  box-shadow: var(--shadow-md);
  transform: translateY(-2px);
  border-color: var(--primary-color);
}

.improvement-card .card-icon {
  font-size: 32px;
  margin-bottom: 12px;
}

.improvement-card h4 {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 8px;
}

.improvement-card p {
  font-size: 13px;
  color: var(--text-secondary);
  margin-bottom: 0;
  line-height: 1.5;
}

/* 逐题回顾 */
.review-header-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 20px;
}

.review-section-title {
  margin-bottom: 0;
}

.btn-toggle-all {
  flex-shrink: 0;
  padding: 6px 14px;
  border-radius: var(--radius-round);
  border: 1px solid var(--border-color);
  background: white;
  color: var(--text-regular);
  font-size: 13px;
  font-family: inherit;
  cursor: pointer;
  transition: var(--transition);
}

.btn-toggle-all:hover {
  border-color: var(--primary-color);
  color: var(--primary-color);
}

.review-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.review-item {
  border: 1px solid var(--border-light);
  border-radius: var(--radius-md);
  overflow: hidden;
  transition: var(--transition);
}

.review-item:hover {
  border-color: var(--primary-color);
  box-shadow: var(--shadow-sm);
}

.review-item-header {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  border: none;
  background: white;
  text-align: left;
  font-family: inherit;
  font-size: 14px;
  color: var(--text-primary);
  cursor: pointer;
  transition: var(--transition);
}

.review-item-header:hover {
  background: var(--bg-color);
}

.review-order {
  flex-shrink: 0;
  width: 24px;
  height: 24px;
  border-radius: 50%;
  background: rgba(64, 158, 255, 0.1);
  color: var(--primary-color);
  font-size: 12px;
  font-weight: 600;
  display: inline-flex;
  align-items: center;
  justify-content: center;
}

.review-question {
  flex: 1;
  min-width: 0;
  font-weight: 500;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.review-score {
  flex-shrink: 0;
  padding: 3px 10px;
  border-radius: var(--radius-round);
  font-size: 12px;
  font-weight: 600;
}

.review-score.level-high {
  background: rgba(103, 194, 58, 0.1);
  color: var(--success-color);
}

.review-score.level-medium {
  background: rgba(230, 162, 60, 0.1);
  color: var(--warning-color);
}

.review-score.level-low {
  background: rgba(245, 108, 108, 0.1);
  color: var(--danger-color);
}

.review-chevron {
  flex-shrink: 0;
  width: 14px;
  text-align: center;
  color: var(--text-secondary);
  font-size: 14px;
}

.review-body {
  padding: 16px 20px 20px 52px;
  border-top: 1px solid var(--border-light);
  background: #fafbfc;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.review-field-label {
  font-size: 12px;
  font-weight: 600;
  color: var(--text-secondary);
  margin-bottom: 6px;
}

.review-field-content {
  font-size: 14px;
  line-height: 1.8;
  color: var(--text-regular);
  white-space: pre-wrap;
}

.review-key-points {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.review-key-point {
  padding: 4px 12px;
  background: rgba(64, 158, 255, 0.1);
  color: var(--primary-color);
  border-radius: var(--radius-round);
  font-size: 13px;
}

/* 操作按钮 */
.report-actions {
  display: flex;
  justify-content: center;
  gap: 16px;
  margin-top: 32px;
}

/* 额外操作按钮 */
.report-actions-extra {
  display: flex;
  justify-content: center;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 16px;
}

.report-actions-extra .btn-action {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 10px 24px;
  border-radius: var(--radius-sm);
  font-size: 14px;
  font-weight: 500;
  border: 1px solid var(--border-light);
  background: white;
  color: var(--text-regular);
  text-decoration: none;
  cursor: pointer;
  transition: all 0.2s ease;
}

.report-actions-extra .btn-action:hover {
  border-color: var(--primary-color);
  color: var(--primary-color);
  box-shadow: 0 2px 6px rgba(64, 158, 255, 0.15);
  transform: translateY(-1px);
}

.report-actions-extra .btn-action .action-icon {
  font-size: 16px;
}

/* 得分趋势比较 */
.score-trend {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 14px;
  border-radius: 12px;
  font-size: 13px;
  font-weight: 600;
  margin-top: 8px;
}

.score-trend.trend-up {
  background: rgba(103, 194, 58, 0.1);
  color: var(--success-color);
}

.score-trend.trend-down {
  background: rgba(245, 108, 108, 0.1);
  color: var(--danger-color);
}

.score-trend.trend-same {
  background: rgba(230, 162, 60, 0.1);
  color: var(--warning-color);
}

@media (max-width: 640px) {
  .report-card {
    padding: 24px;
  }

  .score-section {
    flex-direction: column;
    gap: 30px;
  }

  .analysis-grid {
    grid-template-columns: 1fr;
  }

  .improvement-cards {
    grid-template-columns: 1fr;
  }

  .report-actions-extra {
    flex-direction: column;
    align-items: center;
  }

  .dimension-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .radar-chart {
    height: 300px;
  }

  .review-question {
    white-space: normal;
  }

  .review-body {
    padding: 14px 16px;
  }
}
</style>
