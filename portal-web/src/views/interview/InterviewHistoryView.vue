<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getDifficultyLabel } from '@/mock/data'

type DifficultyKey = 'easy' | 'medium' | 'hard'

/** 字段口径对齐 P-I07 面试记录：overallScore 满分 10.0，totalDuration 单位为秒 */
interface InterviewHistoryRecord {
  recordId: string
  subjectId: string
  subjectName: string
  difficulty: DifficultyKey
  questionCount: number
  overallScore: number
  totalDuration: number
  completedAt: string
  hasReport: boolean
}

// 页内 Mock：第 1 页与原型 4 条记录完全一致，第 2 页为同口径补充记录
const allRecords = ref<InterviewHistoryRecord[]>([
  {
    recordId: 'i001',
    subjectId: 'subj001',
    subjectName: 'AI应用与智能体开发面试',
    difficulty: 'medium',
    questionCount: 10,
    overallScore: 8.5,
    totalDuration: 35 * 60,
    completedAt: '2026-07-03 14:30',
    hasReport: true
  },
  {
    recordId: 'i002',
    subjectId: 'subj011',
    subjectName: 'AI视觉设计面试',
    difficulty: 'easy',
    questionCount: 8,
    overallScore: 9.2,
    totalDuration: 25 * 60,
    completedAt: '2026-06-28 10:15',
    hasReport: true
  },
  {
    recordId: 'i003',
    subjectId: 'subj001',
    subjectName: 'AI应用与智能体开发面试',
    difficulty: 'hard',
    questionCount: 12,
    overallScore: 7.2,
    totalDuration: 40 * 60,
    completedAt: '2026-06-20 16:00',
    hasReport: true
  },
  {
    recordId: 'i004',
    subjectId: 'subj001',
    subjectName: '数据库方向面试',
    difficulty: 'medium',
    questionCount: 10,
    overallScore: 8.8,
    totalDuration: 30 * 60,
    completedAt: '2026-06-15 09:30',
    hasReport: true
  },
  {
    recordId: 'i005',
    subjectId: 'subj006',
    subjectName: 'AI大模型开发面试',
    difficulty: 'medium',
    questionCount: 10,
    overallScore: 9.1,
    totalDuration: 45 * 60,
    completedAt: '2026-06-10 14:00',
    hasReport: true
  },
  {
    recordId: 'i006',
    subjectId: 'subj007',
    subjectName: 'AI测试面试',
    difficulty: 'easy',
    questionCount: 8,
    overallScore: 8.0,
    totalDuration: 48 * 60,
    completedAt: '2026-06-05 10:30',
    hasReport: true
  },
  {
    recordId: 'i007',
    subjectId: 'subj009',
    subjectName: 'AI嵌入式_机器人开发面试',
    difficulty: 'hard',
    questionCount: 12,
    overallScore: 8.8,
    totalDuration: 42 * 60,
    completedAt: '2026-05-30 15:20',
    hasReport: true
  },
  {
    recordId: 'i008',
    subjectId: 'subj008',
    subjectName: 'AI运维面试',
    difficulty: 'medium',
    questionCount: 10,
    overallScore: 8.4,
    totalDuration: 47 * 60,
    completedAt: '2026-05-24 09:00',
    hasReport: true
  }
])

const PAGE_SIZE = 4

const router = useRouter()
const currentPage = ref(1)

const totalPages = computed(() => Math.max(1, Math.ceil(allRecords.value.length / PAGE_SIZE)))
const pageNumbers = computed(() => Array.from({ length: totalPages.value }, (_, index) => index + 1))

const pagedRecords = computed(() => {
  const start = (currentPage.value - 1) * PAGE_SIZE
  return allRecords.value.slice(start, start + PAGE_SIZE)
})

// 统计口径对齐 P-I08：interviewTotal / avgScore / maxScore / totalDuration
const stats = computed(() => {
  const list = allRecords.value
  if (list.length === 0) {
    return { interviewTotal: 0, avgScore: '-', maxScore: '-', totalDuration: '0h' }
  }
  const totalScore = list.reduce((sum, record) => sum + record.overallScore, 0)
  const maxScore = Math.max(...list.map((record) => record.overallScore))
  const totalSeconds = list.reduce((sum, record) => sum + record.totalDuration, 0)
  const totalHours = (totalSeconds / 3600).toFixed(1).replace(/\.0$/, '')
  return {
    interviewTotal: list.length,
    avgScore: Math.round((totalScore / list.length) * 10),
    maxScore: Math.round(maxScore * 10),
    totalDuration: `${totalHours}h`
  }
})

/** 页面按百分制展示综合评分（原型 85 / 92 分口径） */
function displayScore(score: number): number {
  return Math.round(score * 10)
}

function scoreClass(score: number): string {
  const value = displayScore(score)
  if (value >= 90) return 'excellent'
  if (value >= 80) return 'good'
  if (value >= 60) return 'average'
  return 'poor'
}

function durationMinutes(totalDuration: number): number {
  return Math.round(totalDuration / 60)
}

function difficultyLabel(difficulty: DifficultyKey): string {
  return String(getDifficultyLabel(difficulty))
}

function goPage(page: number) {
  if (page < 1 || page > totalPages.value) return
  currentPage.value = page
}

function goReport(record: InterviewHistoryRecord) {
  router.push({
    name: 'interview-report',
    params: { recordId: record.recordId },
    query: {
      subjectId: record.subjectId,
      subjectName: record.subjectName,
      difficulty: record.difficulty,
      questionCount: String(record.questionCount),
      overallScore: String(record.overallScore),
      totalDuration: String(record.totalDuration),
      completedAt: record.completedAt
    }
  })
}

function startAgain(record: InterviewHistoryRecord) {
  router.push({
    path: '/interview/config',
    query: {
      subjectId: record.subjectId,
      subjectName: record.subjectName,
      difficulty: record.difficulty
    }
  })
}

function goInterviewConfig() {
  router.push('/interview/config')
}
</script>

<template>
  <div class="history-page">
    <!-- 页面标题 -->
    <div class="page-header">
      <div class="container">
        <div class="page-header-content">
          <div>
            <h1 class="page-title">面试记录</h1>
            <p class="page-subtitle">查看历史面试，回顾成长历程</p>
          </div>
          <div class="breadcrumb">
            <router-link to="/">首页</router-link>
            <span>/</span>
            <span>面试记录</span>
          </div>
        </div>
      </div>
    </div>

    <div class="container" style="padding: 40px 20px">
      <!-- 统计 -->
      <div class="history-stats">
        <div class="stat-card">
          <div class="stat-number text-primary">{{ stats.interviewTotal }}</div>
          <div class="stat-label">面试总次数</div>
        </div>
        <div class="stat-card">
          <div class="stat-number text-success">{{ stats.avgScore }}</div>
          <div class="stat-label">平均分数</div>
        </div>
        <div class="stat-card">
          <div class="stat-number text-warning">{{ stats.maxScore }}</div>
          <div class="stat-label">最高分数</div>
        </div>
        <div class="stat-card">
          <div class="stat-number">{{ stats.totalDuration }}</div>
          <div class="stat-label">累计时长</div>
        </div>
      </div>

      <!-- 记录列表 -->
      <div v-if="pagedRecords.length > 0" class="history-list">
        <div
          v-for="record in pagedRecords"
          :key="record.recordId"
          class="history-card"
          role="button"
          tabindex="0"
          @click="goReport(record)"
          @keydown.enter="goReport(record)"
        >
          <div class="history-score" :class="scoreClass(record.overallScore)">
            <div class="score-value">{{ displayScore(record.overallScore) }}</div>
            <div class="score-label">分</div>
          </div>
          <div class="history-info">
            <div class="history-title">{{ record.subjectName }}</div>
            <div class="history-meta">
              <span>📅 {{ record.completedAt }}</span>
              <span>⏱️ {{ durationMinutes(record.totalDuration) }}分钟</span>
              <span>📝 {{ record.questionCount }}题</span>
              <span>📊 {{ difficultyLabel(record.difficulty) }}难度</span>
            </div>
          </div>
          <div class="history-actions">
            <button type="button" class="btn btn-primary btn-sm" @click.stop="goReport(record)">
              查看报告
            </button>
            <button type="button" class="btn btn-secondary btn-sm" @click.stop="startAgain(record)">
              再来一次
            </button>
          </div>
        </div>
      </div>

      <!-- 空态 -->
      <div v-else class="empty-state">
        <div class="empty-icon">📭</div>
        <div class="empty-title">暂无面试记录</div>
        <p class="empty-desc">完成一次 AI 模拟面试后，这里会展示你的面试记录</p>
        <button type="button" class="btn btn-primary" @click="goInterviewConfig">开始 AI 面试</button>
      </div>

      <!-- 分页 -->
      <div v-if="allRecords.length > 0" class="pagination" style="margin-top: 32px">
        <div
          class="pagination-item"
          :class="{ disabled: currentPage === 1 }"
          @click="goPage(currentPage - 1)"
        >
          ‹
        </div>
        <div
          v-for="page in pageNumbers"
          :key="page"
          class="pagination-item"
          :class="{ active: page === currentPage }"
          @click="goPage(page)"
        >
          {{ page }}
        </div>
        <div
          class="pagination-item"
          :class="{ disabled: currentPage === totalPages }"
          @click="goPage(currentPage + 1)"
        >
          ›
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.history-stats {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 20px;
  margin-bottom: 32px;
}

.history-card {
  background: white;
  border-radius: var(--radius-lg);
  padding: 24px;
  box-shadow: var(--shadow-sm);
  display: flex;
  align-items: center;
  gap: 20px;
  margin-bottom: 16px;
  transition: var(--transition);
  cursor: pointer;
}

.history-card:hover {
  box-shadow: var(--shadow-md);
  transform: translateX(4px);
}

.history-score {
  width: 72px;
  height: 72px;
  border-radius: 50%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.history-score.excellent {
  background: rgba(103, 194, 58, 0.1);
  color: var(--success-color);
}

.history-score.good {
  background: rgba(64, 158, 255, 0.1);
  color: var(--primary-color);
}

.history-score.average {
  background: rgba(230, 162, 60, 0.1);
  color: var(--warning-color);
}

.history-score.poor {
  background: rgba(245, 108, 108, 0.1);
  color: var(--danger-color);
}

.score-value {
  font-size: 28px;
  font-weight: 700;
}

.score-label {
  font-size: 11px;
}

.history-info {
  flex: 1;
}

.history-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 8px;
}

.history-meta {
  display: flex;
  gap: 20px;
  font-size: 13px;
  color: var(--text-secondary);
}

.history-meta span {
  display: flex;
  align-items: center;
  gap: 6px;
}

.history-actions {
  display: flex;
  gap: 12px;
}

.pagination-item.disabled {
  opacity: 0.45;
  cursor: not-allowed;
}

.pagination-item.disabled:hover {
  color: inherit;
  border-color: var(--border-color);
}

.empty-state {
  text-align: center;
  padding: 60px 0;
}

.empty-icon {
  font-size: 64px;
  margin-bottom: 20px;
}

.empty-title {
  font-size: 18px;
  font-weight: 600;
  margin-bottom: 8px;
}

.empty-desc {
  color: var(--text-secondary);
  margin-bottom: 24px;
}
</style>
