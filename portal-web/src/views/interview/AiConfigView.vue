<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { portalApi } from '@/api/portal'
import { getDifficultyLabel } from '@/store/portalData'

type DifficultyKey = 'easy' | 'medium' | 'hard'

interface SubjectOption {
  id: string
  name: string
  icon: string
}

interface DifficultyOption {
  value: DifficultyKey
  title: string
  description: string
}

const QUOTA_TOTAL = 5
const ANSWER_TIMEOUT_SECONDS = 300
const DEFAULT_QUESTION_COUNT = 10
const INTERVIEW_CONFIG_STORAGE_KEY = 'interviewConfig'
const INTERVIEW_SESSION_STORAGE_KEY = 'interviewSession'

const router = useRouter()

const subjectOptions = ref<SubjectOption[]>([])
const questionCountOptions = ref<number[]>([3, 5, 8, 10, 15])

const difficultyOptions: DifficultyOption[] = [
  { value: 'easy', title: '基础面试', description: '适合初学者，考察基础知识掌握程度，题目较为基础' },
  { value: 'medium', title: '进阶面试', description: '适合有1-3年经验，考察实际应用能力和项目经验' },
  { value: 'hard', title: '高级面试', description: '适合资深开发者，考察架构设计和深度技术理解' }
]

const selectedSubjectId = ref('')
const selectedDifficulty = ref<DifficultyKey>('medium')
const selectedQuestionCount = ref<number>(DEFAULT_QUESTION_COUNT)
const starting = ref(false)
const remainingCount = ref(0)

const selectedSubject = computed(
  () => subjectOptions.value.find(subject => subject.id === selectedSubjectId.value) || null
)

function selectSubject(subjectId: string) {
  selectedSubjectId.value = subjectId
}

function selectDifficulty(difficulty: DifficultyKey) {
  selectedDifficulty.value = difficulty
}

function difficultyToNum(difficulty: DifficultyKey): number {
  if (difficulty === 'easy') return 1
  if (difficulty === 'hard') return 3
  return 2
}

onMounted(async () => {
  try {
    const config = await portalApi.interviewConfig()
    subjectOptions.value = (config.subjects || []).map((item: any) => ({
      id: String(item.subjectId),
      name: item.subjectName,
      icon: item.icon || '📚'
    }))
    if (subjectOptions.value.length > 0) {
      selectedSubjectId.value = subjectOptions.value[0].id
    }
    if (Array.isArray(config.questionCountOptions) && config.questionCountOptions.length > 0) {
      questionCountOptions.value = config.questionCountOptions
    }
    if (config.defaultCount) {
      selectedQuestionCount.value = Number(config.defaultCount)
    }
    remainingCount.value = Number(config.remainingCount || 0)
  } catch {
    // 错误提示由请求拦截器统一处理
  }
})

async function startInterview() {
  if (starting.value) return
  if (remainingCount.value <= 0) {
    ElMessage.warning('今日AI面试次数已用完，请明天再试')
    return
  }
  const subject = selectedSubject.value
  if (!subject) {
    ElMessage.warning('请选择技术方向')
    return
  }
  if (!questionCountOptions.value.includes(selectedQuestionCount.value)) {
    ElMessage.warning('请选择面试题目数量')
    return
  }

  starting.value = true
  try {
    const session = await portalApi.startInterview(
      Number(subject.id),
      difficultyToNum(selectedDifficulty.value),
      selectedQuestionCount.value
    )
    remainingCount.value = Math.max(0, remainingCount.value - 1)
    const config = {
      direction: subject.name,
      directionId: subject.id,
      subjectId: subject.id,
      subjectName: subject.name,
      difficulty: selectedDifficulty.value,
      difficultyLabel: getDifficultyLabel(selectedDifficulty.value),
      questionCount: selectedQuestionCount.value,
      timeout: ANSWER_TIMEOUT_SECONDS,
      sessionId: session.sessionId
    }
    sessionStorage.setItem(INTERVIEW_CONFIG_STORAGE_KEY, JSON.stringify(config))
    sessionStorage.setItem(INTERVIEW_SESSION_STORAGE_KEY, JSON.stringify({
      sessionId: session.sessionId,
      subjectId: String(subject.id),
      subjectName: subject.name,
      difficulty: selectedDifficulty.value,
      difficultyNum: difficultyToNum(selectedDifficulty.value),
      questionCount: session.questionCount,
      questions: session.questions
    }))
    ElMessage.info('正在初始化AI面试官...')
    setTimeout(() => {
      router.push({
        path: '/interview/session',
        query: {
          direction: subject.name,
          subjectId: subject.id,
          subjectName: subject.name,
          difficulty: selectedDifficulty.value,
          questionCount: String(selectedQuestionCount.value),
          timeout: String(ANSWER_TIMEOUT_SECONDS)
        }
      })
    }, 600)
  } catch {
    starting.value = false
  }
}
</script>

<template>
  <div class="ai-config-page">
    <!-- 页面标题 -->
    <div class="page-header">
      <div class="container">
        <div class="page-header-content">
          <div>
            <h1 class="page-title">AI模拟面试</h1>
            <p class="page-subtitle">配置你的面试参数，开始AI面试训练</p>
          </div>
          <div class="breadcrumb">
            <router-link to="/">首页</router-link>
            <span>/</span>
            <span>AI面试</span>
          </div>
        </div>
      </div>
    </div>

    <div class="config-container">
      <div class="config-card">
        <div class="config-header">
          <h1>🎯 面试配置</h1>
          <p>选择适合你的面试方向和难度</p>
        </div>

        <!-- 技术方向 -->
        <div class="section-title">
          <span>📂</span>
          <span>选择技术方向</span>
        </div>
        <div class="direction-grid">
          <div
            v-for="subject in subjectOptions"
            :key="subject.id"
            class="direction-item"
            :class="{ selected: selectedSubjectId === subject.id }"
            @click="selectSubject(subject.id)"
          >
            <div class="direction-icon">{{ subject.icon }}</div>
            <div class="direction-name">{{ subject.name }}</div>
          </div>
        </div>

        <!-- 难度选择 -->
        <div class="section-title">
          <span>📈</span>
          <span>选择面试难度</span>
        </div>
        <div class="difficulty-grid">
          <div
            v-for="difficulty in difficultyOptions"
            :key="difficulty.value"
            class="difficulty-item"
            :class="[difficulty.value, { selected: selectedDifficulty === difficulty.value }]"
            @click="selectDifficulty(difficulty.value)"
          >
            <div class="difficulty-header">
              <span class="difficulty-badge" :class="difficulty.value">
                {{ getDifficultyLabel(difficulty.value) }}
              </span>
              <span class="difficulty-title">{{ difficulty.title }}</span>
            </div>
            <p class="difficulty-desc">{{ difficulty.description }}</p>
          </div>
        </div>

        <!-- 面试设置 -->
        <div class="section-title">
          <span>⚙️</span>
          <span>面试设置</span>
        </div>
        <div class="settings-grid">
          <div class="setting-item">
            <span class="setting-label">面试题目数量</span>
            <div class="setting-control">
              <select v-model.number="selectedQuestionCount" aria-label="面试题目数量">
                <option v-for="count in questionCountOptions" :key="count" :value="count">
                  {{ count }}题
                </option>
              </select>
            </div>
          </div>
          <div class="setting-item">
            <span class="setting-label">回答超时时间</span>
            <div class="setting-control">
              <span class="setting-fixed">5分钟</span>
            </div>
          </div>
        </div>

        <!-- 今日配额 -->
        <div class="quota-info">
          <p>今日剩余AI面试次数：<strong>{{ remainingCount }}</strong> / {{ QUOTA_TOTAL }} 次</p>
          <p v-if="remainingCount === 0" class="quota-exhausted">
            今日次数已用完，请明天 0 点后再试
          </p>
        </div>

        <!-- 开始按钮 -->
        <button
          type="button"
          class="btn btn-primary start-btn"
          :disabled="remainingCount === 0 || starting"
          :title="remainingCount === 0 ? '今日AI面试次数已用完' : ''"
          @click="startInterview"
        >
          <template v-if="starting">⏳ 正在初始化AI面试官...</template>
          <template v-else>🚀 开始AI面试</template>
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.config-container {
  max-width: 800px;
  margin: 0 auto;
  padding: 40px 20px;
}

.config-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-md);
  padding: 40px;
}

.config-header {
  text-align: center;
  margin-bottom: 40px;
}

.config-header h1 {
  font-size: 28px;
  font-weight: 700;
  margin-bottom: 12px;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  -webkit-background-clip: text;
  -webkit-text-fill-color: transparent;
  background-clip: text;
}

.config-header p {
  color: var(--text-secondary);
  font-size: 16px;
}

/* 技术方向选择 */
.section-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 16px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.direction-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
  margin-bottom: 32px;
}

.direction-item {
  padding: 20px 16px;
  border: 2px solid var(--border-light);
  border-radius: var(--radius-lg);
  text-align: center;
  cursor: pointer;
  transition: var(--transition);
}

.direction-item:hover {
  border-color: var(--primary-light);
  transform: translateY(-2px);
}

.direction-item.selected {
  border-color: var(--primary-color);
  background: rgba(64, 158, 255, 0.05);
}

.direction-icon {
  font-size: 36px;
  margin-bottom: 10px;
}

.direction-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--text-primary);
}

/* 难度选择 */
.difficulty-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 16px;
  margin-bottom: 32px;
}

.difficulty-item {
  padding: 24px;
  border: 2px solid var(--border-light);
  border-radius: var(--radius-lg);
  cursor: pointer;
  transition: var(--transition);
}

.difficulty-item:hover {
  border-color: var(--primary-light);
}

.difficulty-item.selected {
  border-color: var(--primary-color);
  background: rgba(64, 158, 255, 0.05);
}

.difficulty-item.selected.easy {
  border-color: var(--success-color);
  background: rgba(103, 194, 58, 0.05);
}

.difficulty-item.selected.medium {
  border-color: var(--warning-color);
  background: rgba(230, 162, 60, 0.05);
}

.difficulty-item.selected.hard {
  border-color: var(--danger-color);
  background: rgba(245, 108, 108, 0.05);
}

.difficulty-header {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.difficulty-badge {
  padding: 4px 10px;
  border-radius: var(--radius-round);
  font-size: 12px;
  font-weight: 500;
}

.difficulty-badge.easy {
  background: rgba(103, 194, 58, 0.15);
  color: var(--success-color);
}

.difficulty-badge.medium {
  background: rgba(230, 162, 60, 0.15);
  color: var(--warning-color);
}

.difficulty-badge.hard {
  background: rgba(245, 108, 108, 0.15);
  color: var(--danger-color);
}

.difficulty-title {
  font-size: 16px;
  font-weight: 600;
}

.difficulty-desc {
  font-size: 13px;
  color: var(--text-secondary);
  line-height: 1.6;
}

/* 面试设置 */
.settings-grid {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 20px;
  margin-bottom: 32px;
}

.setting-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 16px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
}

.setting-label {
  font-size: 14px;
  color: var(--text-primary);
}

.setting-control select {
  padding: 8px 32px 8px 12px;
  border: 1px solid var(--border-color);
  border-radius: var(--radius-sm);
  font-size: 14px;
  background: white;
  appearance: none;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='12' height='12' viewBox='0 0 12 12'%3E%3Cpath fill='%23909399' d='M6 8L1 3h10z'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 8px center;
}

/* 固定项（不可选） */
.setting-fixed {
  display: inline-block;
  padding: 8px 12px;
  font-size: 14px;
  color: var(--text-secondary);
  background: white;
  border: 1px dashed var(--border-color);
  border-radius: var(--radius-sm);
}

/* 今日剩余 */
.quota-info {
  text-align: center;
  padding: 16px;
  background: linear-gradient(135deg, rgba(64, 158, 255, 0.1) 0%, rgba(118, 75, 162, 0.1) 100%);
  border-radius: var(--radius-md);
  margin-bottom: 32px;
}

.quota-info p {
  font-size: 14px;
  color: var(--text-secondary);
}

.quota-info strong {
  color: var(--primary-color);
  font-size: 18px;
}

.quota-info p.quota-exhausted {
  margin-top: 6px;
  font-size: 12px;
  color: var(--danger-color);
}

/* 开始按钮 */
.start-btn {
  width: 100%;
  padding: 16px;
  font-size: 18px;
  font-weight: 600;
  border-radius: var(--radius-lg);
}

.start-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
  transform: none;
  box-shadow: none;
}

.start-btn:disabled:hover {
  transform: none;
  box-shadow: none;
}

@media (max-width: 768px) {
  .direction-grid {
    grid-template-columns: repeat(2, 1fr);
  }

  .difficulty-grid {
    grid-template-columns: 1fr;
  }

  .settings-grid {
    grid-template-columns: 1fr;
  }
}
</style>
