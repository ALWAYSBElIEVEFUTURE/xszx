<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import {
  PortalData,
  completeRouteCourse as submitRouteCourseComplete,
  formatDuration,
  getCoursesByIds,
  getRouteProgress,
  getRoutesBySubjectId,
  getSubjectById
} from '@/store/portalData'

interface SubjectItem {
  id: string
  name: string
  icon: string
  sort?: number
}

interface CourseItem {
  id: string
  bvid: string
  title: string
  duration: string
  durationMin: number
  pic?: string
}

interface RouteProgress {
  total: number
  completed: number
  percent: number
}

interface RouteItem {
  id: string
  name: string
  subjectId: string
  description: string
  suitableFor: string
  courseIds: string[]
  sort?: number
  lastLearnedAt?: string | null
  completedCourseIds: string[]
}

const allSubjects = PortalData.subjects as unknown as SubjectItem[]

const subjectCards = computed(() => {
  return allSubjects
    .slice()
    .sort((a, b) => (a.sort || 0) - (b.sort || 0))
    .map(subject => ({
      subject,
      routes: getRoutesBySubjectId(subject.id) as unknown as RouteItem[]
    }))
})

const currentSubjectId = ref<string | null>(null)
const currentRouteId = ref<string | null>(null)
// 课程标记完成后递增，用于驱动路线 Tab、路线头部进度与课程状态刷新（Mock 数据为普通对象）
const routeRevision = ref(0)
const emptyHintText = ref('👆 请选择一个学科方向，查看对应的系统化学习路线')
const detailAreaRef = ref<HTMLElement | null>(null)
const failedThumbs = reactive<Record<string, boolean>>({})

const subjectRoutes = computed<RouteItem[]>(() => {
  if (!currentSubjectId.value) return []
  return getRoutesBySubjectId(currentSubjectId.value) as unknown as RouteItem[]
})

const activeRoute = computed<RouteItem | null>(() => {
  const routes = subjectRoutes.value
  if (routes.length === 0) return null
  return routes.find(route => route.id === currentRouteId.value) || routes[0]
})

const activeSubject = computed<SubjectItem | null>(() => {
  const route = activeRoute.value
  if (!route) return null
  return (getSubjectById(route.subjectId) as unknown as SubjectItem | null) || null
})

const routeBadge = computed(() => {
  return (activeRoute.value?.suitableFor || '').replace('🎓 ', '')
})

const routeTabItems = computed(() => {
  void routeRevision.value
  return subjectRoutes.value.map(route => ({
    route,
    progress: getRouteProgress(route) as unknown as RouteProgress
  }))
})

const routeSummary = computed(() => {
  void routeRevision.value
  const route = activeRoute.value
  if (!route) {
    return {
      totalCourses: 0,
      totalDurationMin: 0,
      courses: [] as CourseItem[],
      progress: { total: 0, completed: 0, percent: 0 } as RouteProgress
    }
  }
  const courses = getCoursesByIds(route.courseIds || []) as unknown as CourseItem[]
  const totalDurationMin = courses.reduce((sum, course) => sum + (course.durationMin || 0), 0)
  return {
    totalCourses: courses.length,
    totalDurationMin,
    courses,
    progress: getRouteProgress(route) as unknown as RouteProgress
  }
})

function formatMinutes(minutes: number): string {
  if (!minutes) return '0 分钟'
  const hour = Math.floor(minutes / 60)
  const minute = Math.round(minutes % 60)
  if (hour > 0 && minute > 0) return `${hour} 小时 ${minute} 分钟`
  if (hour > 0) return `${hour} 小时`
  return `${minute} 分钟`
}

let scrollTimer: number | undefined

// 选中学科：默认选中「最近学习优先」的第一条路线；keepRouteId 用于同一学科内切换路线
function selectSubject(subjectId: string, keepRouteId?: string) {
  currentSubjectId.value = subjectId
  const routes = getRoutesBySubjectId(subjectId) as unknown as RouteItem[]

  if (routes.length === 0) {
    currentRouteId.value = null
    emptyHintText.value = '😅 该学科暂无学习路线，敬请期待'
    return
  }

  emptyHintText.value = '👆 请选择一个学科方向，查看对应的系统化学习路线'
  const target = (keepRouteId && routes.find(route => route.id === keepRouteId)) || routes[0]
  currentRouteId.value = target.id

  if (!keepRouteId) {
    if (scrollTimer !== undefined) window.clearTimeout(scrollTimer)
    scrollTimer = window.setTimeout(() => {
      detailAreaRef.value?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    }, 50)
  }
}

function selectTab(routeId: string) {
  if (currentSubjectId.value) {
    selectSubject(currentSubjectId.value, routeId)
  }
}

onBeforeUnmount(() => {
  if (scrollTimer !== undefined) window.clearTimeout(scrollTimer)
})

function isCourseCompleted(courseId: string): boolean {
  void routeRevision.value
  const route = activeRoute.value
  if (!route) return false
  const completedIds = route.completedCourseIds || []
  return completedIds.indexOf(courseId) >= 0
}

// 标记课程已学完：只能标记、不可取消，重复标记幂等（对齐 P-R03 / D4-24）
async function markCourseCompleted(courseId: string) {
  const route = activeRoute.value
  if (!route) return
  if (!route.completedCourseIds) route.completedCourseIds = []
  if (route.completedCourseIds.indexOf(courseId) >= 0) return

  try {
    await submitRouteCourseComplete(route.id, courseId)
    route.completedCourseIds.push(courseId)
    routeRevision.value++
    ElMessage.success('已标记为学完，进度已更新')
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

function onThumbError(courseId: string) {
  failedThumbs[courseId] = true
}
</script>

<template>
  <div class="routes-page">
    <!-- 页面标题 -->
    <div class="page-header">
      <div class="container">
        <div class="page-header-content">
          <div>
            <h1 class="page-title">学习路线</h1>
            <p class="page-subtitle">系统化的学习路径，助你成为技术大牛</p>
          </div>
          <div class="breadcrumb">
            <router-link to="/">首页</router-link>
            <span>/</span>
            <span>学习路线</span>
          </div>
        </div>
      </div>
    </div>

    <!-- 内容区域 -->
    <div class="container routes-container">
      <!-- 学科选择标题 -->
      <h2 class="routes-heading">选择学科方向</h2>
      <p class="routes-subheading">选择一个学科，查看该学科的学习路线与学习进度</p>

      <!-- 学科网格 -->
      <div class="subject-grid">
        <div
          v-for="item in subjectCards"
          :key="item.subject.id"
          class="subject-card fade-in-up"
          :class="{
            active: item.subject.id === currentSubjectId,
            'no-route': item.routes.length === 0
          }"
          @click="selectSubject(item.subject.id)"
        >
          <span class="subject-icon">{{ item.subject.icon }}</span>
          <div class="subject-name">{{ item.subject.name }}</div>
          <div class="subject-route-count">
            {{ item.routes.length > 0 ? `${item.routes.length} 条路线` : '暂未开放' }}
          </div>
        </div>
      </div>

      <!-- 路线详情区域（选中学科且存在路线时展示） -->
      <div ref="detailAreaRef" class="route-detail-area" :class="{ visible: !!activeRoute }">
        <template v-if="activeRoute">
          <!-- 路线切换（学科有多条路线时展示） -->
          <div v-if="subjectRoutes.length > 1" class="route-tabs">
            <span class="route-tabs-label">本学科共 {{ subjectRoutes.length }} 条路线：</span>
            <div
              v-for="item in routeTabItems"
              :key="item.route.id"
              class="route-tab"
              :class="{ active: item.route.id === activeRoute.id }"
              @click="selectTab(item.route.id)"
            >
              <span>{{ item.route.name }}</span>
              <span class="route-tab-progress">{{ item.progress.completed }}/{{ item.progress.total }}</span>
            </div>
          </div>

          <!-- 路线头部 -->
          <div class="route-header-card">
            <div class="route-title-row">
              <span v-if="activeSubject" class="route-subject-icon">{{ activeSubject.icon }}</span>
              <span class="route-name">{{ activeRoute.name }}</span>
              <span class="route-badge">{{ routeBadge }}</span>
            </div>
            <div class="route-desc">{{ activeRoute.description }}</div>
            <div class="route-stats">
              <span class="route-stat-item">
                📚 共 <span class="stat-val">{{ routeSummary.totalCourses }}</span> 门课程
              </span>
              <span class="route-stat-item">
                ⏱ 总计 <span class="stat-val">{{ formatMinutes(routeSummary.totalDurationMin) }}</span>
              </span>
              <span class="route-stat-item">🎯 <span class="stat-val">按列表顺序学习</span></span>
            </div>
            <div class="route-progress-row">
              <div class="progress-bar">
                <div class="progress-bar-inner" :style="{ width: routeSummary.progress.percent + '%' }"></div>
              </div>
              <span class="route-progress-text">
                已完成
                <span class="stat-val">{{ routeSummary.progress.completed }}/{{ routeSummary.progress.total }}</span>
                门 · {{ routeSummary.progress.percent }}%
              </span>
            </div>
          </div>

          <!-- 路线课程列表（按学习顺序） -->
          <div class="route-courses-list">
            <div class="route-courses-card fade-in-up">
              <div class="route-courses-header">
                <div class="route-courses-title">📚 路线课程</div>
                <div class="route-courses-tip">共 {{ routeSummary.courses.length }} 门课程，按顺序学习效果更佳</div>
              </div>

              <div v-if="routeSummary.courses.length > 0" class="courses-list">
                <div
                  v-for="(course, idx) in routeSummary.courses"
                  :key="course.id"
                  class="course-item"
                  :class="{ completed: isCourseCompleted(course.id) }"
                >
                  <div class="course-order">{{ idx + 1 }}</div>
                  <div class="course-thumb">
                    <img
                      v-if="course.pic && !failedThumbs[course.id]"
                      :src="course.pic"
                      :alt="course.title"
                      class="course-thumb-img"
                      loading="lazy"
                      referrerpolicy="no-referrer"
                      @error="onThumbError(course.id)"
                    />
                    <div v-else class="thumb-placeholder">🎬</div>
                  </div>
                  <div class="course-info">
                    <div class="course-title">{{ course.title }}</div>
                    <div class="course-meta">
                      <span class="bvid-badge">{{ course.bvid }}</span>
                      <span>⏱ {{ formatDuration(course.duration) }}</span>
                    </div>
                  </div>
                  <div class="course-actions">
                    <a
                      class="btn-bilibili"
                      :href="`https://www.bilibili.com/video/${course.bvid}`"
                      target="_blank"
                      rel="noopener noreferrer"
                    >▶ 去B站学习</a>
                    <button
                      v-if="!isCourseCompleted(course.id)"
                      class="btn-complete"
                      type="button"
                      @click="markCourseCompleted(course.id)"
                    >标记已学完</button>
                    <button v-else class="btn-complete done" type="button" disabled>✓ 已学完</button>
                  </div>
                </div>
              </div>
              <div v-else class="courses-empty">📺 课程筹备中，敬请期待</div>
            </div>
          </div>
        </template>
      </div>

      <!-- 空状态提示 -->
      <div v-if="!activeRoute" class="route-empty-hint">{{ emptyHintText }}</div>
    </div>
  </div>
</template>

<style scoped>
.routes-container {
  padding: 40px 20px;
}

.routes-heading {
  font-size: 18px;
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 16px;
}

.routes-subheading {
  font-size: 13px;
  color: var(--text-secondary);
  margin-bottom: 20px;
  margin-top: -10px;
}

/* ========== 学科选择网格：一排 5 个，9 个学科正好两排 ========== */
.subject-grid {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 16px;
  margin-bottom: 32px;
}

.subject-card {
  background: white;
  border: 2px solid var(--border-light);
  border-radius: var(--radius-lg);
  padding: 20px 16px;
  cursor: pointer;
  transition: var(--transition);
  text-align: center;
  position: relative;
}

.subject-card:hover {
  border-color: var(--primary-color);
  box-shadow: var(--shadow-sm);
  transform: translateY(-2px);
}

.subject-card.active {
  border-color: var(--primary-color);
  background: rgba(64, 158, 255, 0.04);
  box-shadow: 0 0 0 3px rgba(64, 158, 255, 0.15);
}

/* 无启用路线的学科：卡片弱化，仍可点击查看空态提示 */
.subject-card.no-route {
  opacity: 0.68;
  background: var(--bg-color);
}

.subject-card .subject-icon {
  font-size: 36px;
  display: block;
  margin-bottom: 8px;
}

.subject-card .subject-name {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 4px;
}

/* 学科卡片副信息：仅展示路线数量（进度在路线详情区展示） */
.subject-card .subject-route-count {
  font-size: 12px;
  color: var(--text-secondary);
}

/* ========== 进度条（路线头部） ========== */
.progress-bar {
  height: 8px;
  background: #eef1f5;
  border-radius: var(--radius-round);
  overflow: hidden;
}

.progress-bar .progress-bar-inner {
  height: 100%;
  background: linear-gradient(135deg, var(--primary-color), #79bbff);
  border-radius: inherit;
  transition: width 0.3s ease;
}

/* ========== 路线切换（一个学科可有多条路线） ========== */
.route-tabs {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 16px;
}

.route-tabs-label {
  font-size: 13px;
  color: var(--text-secondary);
}

.route-tab {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 8px 16px;
  font-size: 13px;
  font-weight: 500;
  color: var(--text-regular);
  background: white;
  border: 1px solid var(--border-light);
  border-radius: var(--radius-round);
  cursor: pointer;
  transition: var(--transition);
}

.route-tab:hover {
  color: var(--primary-color);
  border-color: var(--primary-color);
}

.route-tab.active {
  color: white;
  background: var(--primary-color);
  border-color: var(--primary-color);
}

.route-tab .route-tab-progress {
  padding: 1px 8px;
  font-size: 11px;
  border-radius: var(--radius-round);
  background: rgba(64, 158, 255, 0.12);
  color: var(--primary-color);
}

.route-tab.active .route-tab-progress {
  background: rgba(255, 255, 255, 0.25);
  color: white;
}

/* ========== 路线详情容器 ========== */
.route-detail-area {
  display: none;
  scroll-margin-top: 80px;
}

.route-detail-area.visible {
  display: block;
  animation: fadeInUp 0.4s ease forwards;
}

/* ========== 路线头部 ========== */
.route-header-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  padding: 28px 32px;
  margin-bottom: 28px;
}

.route-header-card .route-title-row {
  display: flex;
  align-items: center;
  gap: 14px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.route-subject-icon {
  font-size: 28px;
}

.route-header-card .route-name {
  font-size: 24px;
  font-weight: 700;
  color: var(--text-primary);
}

.route-header-card .route-badge {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 4px 12px;
  font-size: 13px;
  font-weight: 500;
  background: rgba(64, 158, 255, 0.1);
  color: var(--primary-color);
  border-radius: var(--radius-round);
  white-space: nowrap;
}

.route-header-card .route-desc {
  font-size: 14px;
  color: var(--text-regular);
  line-height: 1.6;
  margin-bottom: 16px;
}

.route-header-card .route-stats {
  display: flex;
  gap: 24px;
  flex-wrap: wrap;
}

.route-header-card .route-stat-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  color: var(--text-secondary);
}

.route-header-card .route-stat-item .stat-val {
  font-weight: 600;
  color: var(--text-primary);
}

/* 路线进度行 */
.route-progress-row {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 18px;
  padding-top: 16px;
  border-top: 1px solid var(--border-light);
}

.route-progress-row .progress-bar {
  flex: 1;
  max-width: 420px;
}

.route-progress-row .route-progress-text {
  font-size: 13px;
  color: var(--text-secondary);
  white-space: nowrap;
}

.route-progress-row .route-progress-text .stat-val {
  font-weight: 600;
  color: var(--primary-color);
}

/* ========== 路线课程区 ========== */
.route-courses-list {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.route-courses-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  padding: 20px 24px;
  transition: var(--transition);
}

.route-courses-card:hover {
  box-shadow: var(--shadow-md);
}

.route-courses-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 4px;
}

.route-courses-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--text-primary);
}

.route-courses-tip {
  font-size: 12px;
  color: var(--text-secondary);
}

/* ========== 课程列表 ========== */
.courses-list {
  display: flex;
  flex-direction: column;
  gap: 10px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--border-light);
}

.course-order {
  width: 26px;
  height: 26px;
  border-radius: 50%;
  background: rgba(64, 158, 255, 0.1);
  color: var(--primary-color);
  font-size: 12px;
  font-weight: 700;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.course-item {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 10px 12px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
  transition: var(--transition);
}

.course-item:hover {
  background: rgba(64, 158, 255, 0.05);
}

/* 已学完的课程 */
.course-item.completed {
  background: rgba(103, 194, 58, 0.07);
}

.course-item.completed .course-order {
  background: rgba(103, 194, 58, 0.15);
  color: #67c23a;
}

.course-thumb {
  width: 120px;
  height: 68px;
  border-radius: 6px;
  background: linear-gradient(135deg, #eef2ff 0%, #e0e7ff 50%, #f3e8ff 100%);
  background-size: cover;
  background-position: center;
  flex-shrink: 0;
  position: relative;
  overflow: hidden;
}

.course-thumb-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.course-thumb .thumb-placeholder {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  color: #c0c4cc;
}

.course-info {
  flex: 1;
  min-width: 0;
}

.course-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 6px;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  line-height: 1.4;
}

.course-item.completed .course-title {
  color: var(--text-secondary);
}

.course-meta {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 12px;
  color: var(--text-secondary);
  flex-wrap: wrap;
}

.course-meta .bvid-badge {
  display: inline-block;
  padding: 2px 8px;
  background: rgba(230, 162, 60, 0.1);
  color: #e6a23c;
  border-radius: 4px;
  font-size: 11px;
  font-family: monospace;
}

.course-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.btn-bilibili {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 14px;
  font-size: 12px;
  font-weight: 500;
  background: linear-gradient(135deg, #fb7299, #f5728b);
  color: white;
  border: none;
  border-radius: var(--radius-round);
  cursor: pointer;
  transition: var(--transition);
  white-space: nowrap;
  text-decoration: none;
  flex-shrink: 0;
}

.btn-bilibili:hover {
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgba(251, 114, 153, 0.4);
  color: white;
}

/* 标记已学完 */
.btn-complete {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 6px 14px;
  font-size: 12px;
  font-weight: 500;
  background: white;
  color: var(--primary-color);
  border: 1px solid var(--primary-color);
  border-radius: var(--radius-round);
  cursor: pointer;
  transition: var(--transition);
  white-space: nowrap;
  flex-shrink: 0;
}

.btn-complete:hover {
  background: rgba(64, 158, 255, 0.08);
}

.btn-complete.done {
  background: #f4f6f9;
  color: #67c23a;
  border-color: #d9e6c8;
  cursor: default;
}

.courses-empty {
  padding: 16px;
  text-align: center;
  font-size: 14px;
  color: var(--text-secondary);
  background: var(--bg-color);
  border-radius: var(--radius-md);
  margin-top: 12px;
}

/* ========== 空状态提示 ========== */
.route-empty-hint {
  padding: 20px;
  text-align: center;
  font-size: 14px;
  color: var(--text-secondary);
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
}

/* ========== 动画 ========== */
@keyframes fadeInUp {
  from { opacity: 0; transform: translateY(20px); }
  to { opacity: 1; transform: translateY(0); }
}

.fade-in-up {
  animation: fadeInUp 0.4s ease forwards;
}

/* ========== 响应式 ========== */
@media (max-width: 1200px) {
  .subject-grid {
    grid-template-columns: repeat(4, 1fr);
  }
}

@media (max-width: 1024px) {
  .subject-grid {
    grid-template-columns: repeat(3, 1fr);
  }
}

@media (max-width: 768px) {
  .subject-grid {
    grid-template-columns: repeat(2, 1fr);
    gap: 12px;
  }

  .subject-card {
    padding: 16px 12px;
  }

  .subject-card .subject-icon {
    font-size: 28px;
  }

  .route-header-card {
    padding: 20px;
  }

  .route-header-card .route-stats {
    gap: 12px;
  }

  .route-progress-row {
    flex-wrap: wrap;
  }

  .route-courses-card {
    padding: 16px;
  }

  .course-order {
    width: 22px;
    height: 22px;
  }

  .course-item {
    flex-wrap: wrap;
  }

  .course-thumb {
    width: 80px;
    height: 46px;
  }

  .course-actions {
    width: 100%;
    justify-content: flex-end;
  }
}

@media (max-width: 480px) {
  .subject-grid {
    grid-template-columns: repeat(2, 1fr);
    gap: 10px;
  }
}
</style>
