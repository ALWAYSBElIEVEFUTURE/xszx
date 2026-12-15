<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import * as echarts from 'echarts'
import type { EChartsOption } from 'echarts'
import { MockData, getDifficultyLabel } from '@/mock/data'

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
  id: 'i001',
  direction: 'AI应用与智能体开发',
  difficulty: 'medium',
  questionCount: 10,
  score: 85,
  startTime: '2026-07-23 14:30:00',
  duration: 35,
  status: 'completed'
}

const SCORE_CIRCLE_RADIUS = 65
const SCORE_CIRCLE_CIRCUMFERENCE = 2 * Math.PI * SCORE_CIRCLE_RADIUS

const route = useRoute()
const router = useRouter()

const interviews = ((MockData.interviews || []) as unknown) as InterviewRecord[]

const dimensions: DimensionItem[] = [
  { name: 'Java基础', score: 90 },
  { name: '数据库', score: 85 },
  { name: '框架应用', score: 82 },
  { name: '分布式', score: 78 },
  { name: '项目经验', score: 88 },
  { name: '系统设计', score: 80 }
]

const strengths: string[] = [
  'Java基础知识扎实，对集合框架理解深入',
  '有实际项目经验，能结合场景回答问题',
  '对Redis分布式锁有较好的理解'
]

const weaknesses: WeaknessItem[] = [
  {
    problem: '对分布式系统CAP理论理解不够深入',
    advice: '建议先把 C / A / P 三者的取舍关系讲清楚，再结合你项目里的实际选择说明为什么这么选。'
  },
  {
    problem: 'MySQL索引优化的实践经验不足',
    advice: '建议以「一条慢 SQL 从发现到改写」为主线准备一段自己的经验，重点讲执行计划怎么看。'
  },
  {
    problem: '系统设计能力需要加强',
    advice: '建议按「需求拆解 → 容量估算 → 选型取舍 → 瓶颈兜底」四步练习口头表达，先说框架再补细节。'
  }
]

const suggestions: string[] = [
  '建议深入学习分布式系统理论，特别是CAP、BASE理论及其在实际项目中的应用',
  '可以通过实际案例学习MySQL索引优化，理解explain执行计划的各个字段含义',
  '多阅读一些系统设计相关的书籍和案例，如《数据密集型应用系统设计》'
]

const improveCards: ImprovCard[] = [
  {
    icon: '📝',
    title: '推荐题目',
    desc: '上面待提升的知识点，可以在题库中心本方向下的对应阶段找到同类题，重点把得分低的那几类重做一遍。',
    to: '/questions'
  },
  {
    icon: '🗺️',
    title: '推荐课程',
    desc: '按本次面试方向进入学习路线，优先补齐待提升项相关的课程，按顺序学比跳着学更稳。',
    to: '/routes'
  },
  {
    icon: '🤖',
    title: '推荐再次面试',
    desc: '保持练习节奏，用同一方向、提高一档难度再练一场，两次报告对比着看进步更清楚。',
    to: '/interview/config'
  }
]

const questionReviews: QuestionReview[] = [
  {
    order: 1,
    questionText: '请先做一个自我介绍，并介绍一下你最近参与的一个AI应用项目。',
    studentAnswer: '面试官您好，我是一名AI应用开发方向的学员。最近我参与了一个基于RAG的企业知识库问答项目，主要负责知识库构建、检索链路和Spring Boot后端接口开发，也参与了Agent工具调用的设计。',
    score: 9,
    feedback: '项目背景和职责表达清晰，能快速让面试官抓住重点；建议补充一句项目成果或量化指标，让经历更有说服力。',
    referencePoints: ['清晰的自我介绍结构', '项目背景与个人职责边界', '可量化的项目成果']
  },
  {
    order: 2,
    questionText: 'Java 中 ArrayList 和 LinkedList 的区别是什么？分别适合什么场景？',
    studentAnswer: 'ArrayList底层是动态数组，按下标随机访问快，尾部追加均摊O(1)，但中间插入删除需要移动元素；LinkedList底层是双向链表，增删节点快，但随机访问需要遍历。实际开发中读多写少用ArrayList，频繁在头部或中间增删时再考虑LinkedList。',
    score: 10,
    feedback: '底层结构、时间复杂度与使用场景都答到了，表述准确，可以顺带提一下ArrayList的扩容机制。',
    referencePoints: ['底层数据结构差异', '随机访问与增删复杂度', '典型使用场景']
  },
  {
    order: 3,
    questionText: 'HashMap 的底层数据结构是什么？链表什么时候转红黑树？',
    studentAnswer: 'JDK 8之后HashMap是数组+链表+红黑树。数组的每个桶先挂链表，当单个桶链表长度达到8且数组长度达到64时转为红黑树，数组扩容时会重新计算索引并拆分链表。',
    score: 10,
    feedback: '关键阈值和转换条件都准确，回答完整。',
    referencePoints: ['数组 + 链表 + 红黑树', '链表长度 8 与数组容量 64', '扩容与重新散列']
  },
  {
    order: 4,
    questionText: '如何基于 Redis 实现分布式锁？需要规避哪些问题？',
    studentAnswer: '可以用 SET key value NX PX 设置带过期时间的锁，value放唯一标识，释放时用Lua脚本比对标识后删除，避免误删别人的锁。还需要考虑锁续期、可重入和主从切换导致的锁失效问题，生产上也可以使用Redisson。',
    score: 9,
    feedback: '核心方案和原子释放讲清楚了，能主动提到续期与Redisson，说明有实践经验。',
    referencePoints: ['SET NX PX 加锁', 'Lua 比对标识释放', '锁续期与误删风险']
  },
  {
    order: 5,
    questionText: 'Redis 的持久化方式有哪些？各自适用什么场景？',
    studentAnswer: 'Redis有RDB和AOF两种持久化方式。RDB是某一时刻的快照，文件紧凑、恢复快，但可能丢失两次快照之间的数据；AOF记录每次写命令，数据更完整，但文件大、恢复慢。线上常采用两者混合持久化。',
    score: 9,
    feedback: '两种方式的原理和取舍都答到了，表达清楚。',
    referencePoints: ['RDB 快照与恢复速度', 'AOF 日志与数据完整性', '混合持久化实践']
  },
  {
    order: 6,
    questionText: '请简述 Spring 中 IoC 和 DI 的区别与联系。',
    studentAnswer: 'IoC是控制反转，把对象创建和依赖管理的控制权从业务代码交给Spring容器；DI是依赖注入，是IoC的具体实现方式，容器通过构造器、Setter或字段把依赖注入到Bean中。',
    score: 9,
    feedback: '概念区分准确，能说明两者关系，建议再举一个构造器注入的例子。',
    referencePoints: ['IoC 是设计思想', 'DI 是具体实现', '构造器 / Setter 注入']
  },
  {
    order: 7,
    questionText: '什么是 CAP 理论？在分布式系统中如何权衡？',
    studentAnswer: 'CAP就是一致性、可用性和分区容错性。分布式系统一般选其中两个，比如注册中心选AP，ZooKeeper选CP。',
    score: 6,
    feedback: '知道三个要素和常见例子，但三者取舍关系讲得不够深入，也没有结合自己项目里的实际选择说明原因。',
    referencePoints: ['一致性 C / 可用性 A / 分区容错 P', 'P 必须优先保证', '结合业务场景在 C 与 A 之间权衡']
  },
  {
    order: 8,
    questionText: 'MySQL 中哪些情况会导致索引失效？如何通过执行计划排查慢查询？',
    studentAnswer: '左模糊匹配、对索引列使用函数、OR连接非索引列都可能让索引失效。排查时可以用EXPLAIN看type、key、rows这些字段。',
    score: 7,
    feedback: '常见失效场景答到了，也知道使用EXPLAIN；但缺少真实慢查询的排查过程，建议准备一个从发现到改写的完整案例。',
    referencePoints: ['左模糊 / 函数 / 隐式转换等失效场景', 'EXPLAIN 关注 type、key、rows、Extra', '一条慢 SQL 的排查与改写过程']
  },
  {
    order: 9,
    questionText: '如果让你设计一个高并发的智能问答服务，你会如何拆分模块并做技术选型？',
    studentAnswer: '我会把系统分为接入层、问答编排层、检索层和模型调用层，检索用向量数据库，缓存用Redis，消息队列做削峰，接口层用Spring Boot。',
    score: 7,
    feedback: '能给出基本的分层思路，但容量估算、选型理由和瓶颈兜底讲得不够充分，建议按四步框架完整展开。',
    referencePoints: ['需求拆解与容量估算', '模块拆分与选型取舍', '缓存、限流、降级等瓶颈兜底']
  },
  {
    order: 10,
    questionText: 'RAG 检索增强的完整链路是什么？如何提升召回准确率？',
    studentAnswer: '离线阶段做文档解析、分片、向量化和入库；在线阶段做查询改写、多路召回、重排、上下文拼装和生成。提升召回可以用混合检索、合理分片、查询扩展和重排序。',
    score: 9,
    feedback: '链路完整，优化手段也比较全面，若补充项目中的实际指标会更有说服力。',
    referencePoints: ['离线建库与在线检索', '分片、混合检索、重排', '召回评估与效果指标']
  }
]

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

function scoreToHundred(score: number): number {
  const value = Number(score) || 0
  if (value > 0 && value <= 10) return value * 10
  return value
}

function formatScoreDiff(value: number): string {
  const rounded = Math.round(value * 10) / 10
  return Number.isInteger(rounded) ? String(rounded) : rounded.toFixed(1)
}

const currentRecord = computed<InterviewRecord>(() => {
  const rawParam = route.params.recordId
  const recordId = Array.isArray(rawParam) ? rawParam[0] : rawParam
  if (recordId) {
    const found = interviews.find(item => item.id === recordId)
    if (found) return found
  }
  return interviews.find(item => item.id === 'i001') || FALLBACK_RECORD
})

const metaText = computed(() => {
  const record = currentRecord.value
  const time = record.startTime ? String(record.startTime).slice(0, 16) : ''
  return `${record.direction} · ${difficultyText(record.difficulty)}难度 · ${time}`
})

const totalScore = computed(() => {
  const normalized = scoreToHundred(currentRecord.value.score)
  return Math.max(0, Math.min(100, Math.round(normalized)))
})

const circleDashOffset = computed(() => {
  return SCORE_CIRCLE_CIRCUMFERENCE * (1 - totalScore.value / 100)
})

function findPreviousInterview(currentId: string, direction: string): InterviewRecord | null {
  const current = interviews.find(item => item.id === currentId)
  if (!current) return null
  const currentTime = new Date(String(current.startTime).replace(' ', 'T')).getTime()
  if (Number.isNaN(currentTime)) return null

  let previous: InterviewRecord | null = null
  let previousTime = -Infinity
  interviews.forEach(item => {
    if (item.id === currentId) return
    if (item.status !== 'completed') return
    if (item.score <= 0) return
    // 与原型保持一致：只比较同方向的已完成面试
    if (item.direction !== direction) return
    const itemTime = new Date(String(item.startTime).replace(' ', 'T')).getTime()
    if (Number.isNaN(itemTime)) return
    if (itemTime < currentTime && itemTime > previousTime) {
      previous = item
      previousTime = itemTime
    }
  })
  return previous
}

const trend = computed<TrendInfo | null>(() => {
  const record = currentRecord.value
  const previous = findPreviousInterview(record.id, record.direction)
  if (!previous) return null
  const diff = scoreToHundred(record.score) - scoreToHundred(previous.score)
  if (diff > 0) {
    return { cls: 'trend-up', text: `↑ 较上次提升${formatScoreDiff(diff)}分` }
  }
  if (diff < 0) {
    return { cls: 'trend-down', text: `↓ 较上次下降${formatScoreDiff(Math.abs(diff))}分` }
  }
  return { cls: 'trend-same', text: '→ 与上次持平' }
})

const allReviewsExpanded = computed(() => {
  if (!questionReviews.length) return false
  return questionReviews.every(item => expandedReviews.value[item.order] === true)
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
  questionReviews.forEach(item => {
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
      indicator: dimensions.map(item => ({ name: item.name, max: 100 })),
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
            value: dimensions.map(item => item.score),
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
