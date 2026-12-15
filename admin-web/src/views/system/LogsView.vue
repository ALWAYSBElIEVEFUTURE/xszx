<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { logsApi, type LogQueryParams, type OperationLogItem } from '@/api/logs'
import PaginationJump from '@/components/PaginationJump.vue'

const pageSize = 5
const currentPage = ref(1)
const total = ref(0)
const logs = ref<OperationLogItem[]>([])
const loading = ref(false)
const exporting = ref(false)

const filters = reactive({
  keyword: '',
  operationType: '',
  startDate: '',
  endDate: ''
})

const operationTypeOptions = [
  { value: '', label: '全部操作' },
  { value: '登录', label: '登录' },
  { value: '新增|创建|上传', label: '新增/创建/上传' },
  { value: '修改|更新|编辑', label: '修改/编辑' },
  { value: '删除', label: '删除' },
  { value: '禁用|启用', label: '禁用/启用' },
  { value: '其他', label: '其他' }
]

const totalPages = computed(() => Math.max(1, Math.ceil(total.value / pageSize)))

function buildQuery(): LogQueryParams {
  return {
    keyword: filters.keyword.trim() || undefined,
    operationType: filters.operationType || undefined,
    startDate: filters.startDate || undefined,
    endDate: filters.endDate || undefined
  }
}

async function loadLogs() {
  loading.value = true
  try {
    const result = await logsApi.list({
      ...buildQuery(),
      page: currentPage.value,
      pageSize
    })
    logs.value = result.list || []
    total.value = result.total || 0
    const maxPage = Math.max(1, Math.ceil(total.value / pageSize))
    if (currentPage.value > maxPage) {
      currentPage.value = maxPage
      await loadLogs()
    }
  } catch {
    logs.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

let keywordTimer: ReturnType<typeof setTimeout> | null = null

function handleKeywordInput() {
  if (keywordTimer) clearTimeout(keywordTimer)
  keywordTimer = setTimeout(() => {
    applyFilters()
  }, 300)
}

function applyFilters() {
  currentPage.value = 1
  loadLogs()
}

function goPage(page: number) {
  if (page < 0 || page > totalPages.value || page === currentPage.value) return
  currentPage.value = page
  loadLogs()
}

/** 页码按钮序列（最多显示 5 个页码 + 首尾页与省略号） */
const paginationItems = computed<Array<number | '...'>>(() => {
  const pages = totalPages.value
  if (pages <= 1) return []
  const items: Array<number | '...'> = []
  const maxVisible = 5
  const half = Math.floor(maxVisible / 2)
  let startPage = Math.max(1, currentPage.value - half)
  let endPage = Math.min(pages, startPage + maxVisible - 1)
  if (endPage - startPage + 1 < maxVisible) {
    startPage = Math.max(1, endPage - maxVisible + 1)
  }
  if (startPage > 1) {
    items.push(1)
    if (startPage > 2) items.push('...')
  }
  for (let i = startPage; i <= endPage; i++) {
    items.push(i)
  }
  if (endPage < pages) {
    if (endPage < pages - 1) items.push('...')
    items.push(pages)
  }
  return items
})

function getActionTypeClass(action: string): string {
  const map: Record<string, string> = {
    登录: 'login',
    新增: 'create',
    创建: 'create',
    上传: 'upload',
    修改: 'update',
    更新: 'update',
    编辑: 'update',
    删除: 'delete',
    禁用: 'update',
    启用: 'update',
    禁用启用: 'update',
    导入: 'import',
    导出: 'export',
    登出: 'other'
  }
  for (const key of Object.keys(map)) {
    if (action.includes(key)) return map[key]
  }
  return 'other'
}

function formatDateTime(utcTime: string): string {
  if (!utcTime) return '-'
  const iso = utcTime.endsWith('Z') ? utcTime : `${utcTime}Z`
  const date = new Date(iso)
  if (Number.isNaN(date.getTime())) return utcTime
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`
}

function targetDisplay(item: OperationLogItem): string {
  return item.targetName || item.targetType || '-'
}

function targetFullDisplay(item: OperationLogItem): string {
  if (item.targetType && item.targetName) return `${item.targetType} · ${item.targetName}`
  return item.targetName || item.targetType || '-'
}

// ============================
// 日志详情弹窗（A-G02）
// ============================
const detail = ref<OperationLogItem | null>(null)
const detailLoading = ref(false)

async function showLogDetail(item: OperationLogItem) {
  detailLoading.value = true
  detail.value = item
  try {
    detail.value = await logsApi.detail(item.id)
  } catch {
    // 详情请求失败时保留列表行数据兜底展示
  } finally {
    detailLoading.value = false
  }
}

function closeDetail() {
  detail.value = null
}

// ============================
// 导出 / 清空
// ============================
async function handleExport() {
  if (exporting.value) return
  exporting.value = true
  try {
    await logsApi.exportCsv(buildQuery())
    ElMessage.success('日志导出成功')
    await loadLogs()
  } catch (error) {
    ElMessage.error(error instanceof Error ? error.message : '导出失败，请稍后重试')
  } finally {
    exporting.value = false
  }
}

async function handleClear() {
  if (total.value === 0) {
    ElMessage.info('日志已为空，无需清空')
    return
  }
  try {
    await ElMessageBox.confirm('确定要清空所有操作日志吗？此操作不可恢复！', '确认操作', {
      confirmButtonText: '确定清空',
      cancelButtonText: '取消',
      type: 'warning'
    })
  } catch {
    return
  }
  try {
    await logsApi.clear()
    ElMessage.success('操作日志已全部清空')
    currentPage.value = 1
    await loadLogs()
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

onMounted(() => {
  loadLogs()
})

onBeforeUnmount(() => {
  if (keywordTimer) clearTimeout(keywordTimer)
})
</script>

<template>
  <div class="logs-page">
    <div class="card">
      <div class="card-header">
        <div class="filter-bar">
          <input
            v-model="filters.keyword"
            type="text"
            class="search-input"
            placeholder="搜索用户/操作/目标..."
            @input="handleKeywordInput"
            @keyup.enter="applyFilters"
          />
          <select v-model="filters.operationType" class="filter-select" @change="applyFilters">
            <option
              v-for="option in operationTypeOptions"
              :key="option.value"
              :value="option.value"
            >
              {{ option.label }}
            </option>
          </select>
          <div class="filter-group">
            <label>日期：</label>
            <input
              v-model="filters.startDate"
              type="date"
              class="date-input"
              @change="applyFilters"
            />
            <span class="date-sep">至</span>
            <input
              v-model="filters.endDate"
              type="date"
              class="date-input"
              @change="applyFilters"
            />
          </div>
        </div>
        <div class="header-actions">
          <button class="btn btn-secondary" type="button" :disabled="exporting" @click="handleExport">
            {{ exporting ? '⏳ 导出中...' : '📤 导出日志' }}
          </button>
          <button class="btn btn-danger" type="button" @click="handleClear">🗑️ 清空日志</button>
        </div>
      </div>

      <div class="table-wrapper">
        <table class="table">
          <thead>
            <tr>
              <th>用户</th>
              <th>操作</th>
              <th>目标</th>
              <th>IP地址</th>
              <th>时间</th>
            </tr>
          </thead>
          <tbody>
            <tr v-if="loading">
              <td colspan="5" class="empty-cell">加载中...</td>
            </tr>
            <tr v-else-if="logs.length === 0">
              <td colspan="5" class="empty-cell">暂无匹配的日志记录</td>
            </tr>
            <tr
              v-for="log in logs"
              v-else
              :key="log.id"
              @click="showLogDetail(log)"
            >
              <td>
                <div class="user-cell">
                  <div class="user-avatar">{{ (log.username || '?').charAt(0) }}</div>
                  <span>{{ log.username }}</span>
                </div>
              </td>
              <td>
                <span class="action-type-tag" :class="getActionTypeClass(log.action)">
                  {{ log.action }}
                </span>
              </td>
              <td>
                <span class="log-target-text" :title="targetFullDisplay(log)">
                  {{ targetDisplay(log) }}
                </span>
              </td>
              <td><code class="ip-code">{{ log.ip }}</code></td>
              <td class="time-cell">{{ formatDateTime(log.createdAt) }}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="pagination">
        <div class="pagination-info">
          共 {{ total }} 条记录，第 {{ total > 0 ? currentPage : 0 }}/{{ totalPages }} 页
        </div>
        <div v-if="totalPages > 1" class="pagination-btns">
          <button
            class="page-btn"
            type="button"
            :disabled="currentPage <= 1"
            @click="goPage(currentPage - 1)"
          >
            ‹
          </button>
          <template v-for="(item, index) in paginationItems" :key="`${item}-${index}`">
            <span v-if="item === '...'" class="page-ellipsis">...</span>
            <button
              v-else
              class="page-btn"
              :class="{ active: item === currentPage }"
              type="button"
              @click="goPage(item)"
            >
              {{ item }}
            </button>
          </template>
          <button
            class="page-btn"
            type="button"
            :disabled="currentPage >= totalPages"
            @click="goPage(currentPage + 1)"
          >
            ›
          </button>
          <PaginationJump :current-page="currentPage" :total-pages="totalPages" @jump="goPage" />
        </div>
      </div>
    </div>

    <!-- 日志详情弹窗 -->
    <div v-if="detail" class="modal-overlay active" @click.self="closeDetail">
      <div class="modal">
        <div class="modal-header">
          <h3 class="modal-title">日志详情</h3>
          <button class="modal-close" type="button" @click="closeDetail">×</button>
        </div>
        <div class="modal-body" :class="{ 'is-loading': detailLoading }">
          <div class="detail-row">
            <div class="detail-label">操作用户</div>
            <div class="detail-value">{{ detail.username }}</div>
          </div>
          <div class="detail-row">
            <div class="detail-label">操作类型</div>
            <div class="detail-value">
              <span class="action-type-tag" :class="getActionTypeClass(detail.action)">
                {{ detail.action }}
              </span>
            </div>
          </div>
          <div class="detail-row">
            <div class="detail-label">操作对象</div>
            <div class="detail-value">{{ targetFullDisplay(detail) }}</div>
          </div>
          <div class="detail-row">
            <div class="detail-label">IP地址</div>
            <div class="detail-value"><code class="detail-code">{{ detail.ip }}</code></div>
          </div>
          <div class="detail-row">
            <div class="detail-label">操作时间</div>
            <div class="detail-value">{{ formatDateTime(detail.createdAt) }}</div>
          </div>
          <div class="detail-row">
            <div class="detail-label">日志ID</div>
            <div class="detail-value"><code class="detail-code small">{{ detail.id }}</code></div>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.logs-page {
  color: #303133;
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
  gap: 16px;
  padding: 20px 24px;
  border-bottom: 1px solid #e4e7ed;
  flex-wrap: wrap;
}

.filter-bar {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  align-items: center;
}

.filter-bar .filter-group {
  display: flex;
  align-items: center;
  gap: 6px;
}

.filter-bar .filter-group label {
  font-size: 13px;
  color: #909399;
  white-space: nowrap;
}

.search-input {
  width: 220px;
  padding: 10px 16px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  outline: none;
}

.search-input:focus,
.filter-select:focus,
.date-input:focus {
  border-color: #409eff;
}

.filter-select {
  padding: 10px 36px 10px 16px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  background: white;
  appearance: none;
  background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='12' height='12' viewBox='0 0 12 12'%3E%3Cpath fill='%23909399' d='M6 8L1 3h10z'/%3E%3C/svg%3E");
  background-repeat: no-repeat;
  background-position: right 12px center;
  cursor: pointer;
}

.date-input {
  padding: 10px 16px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  outline: none;
}

.date-sep {
  color: #909399;
}

.header-actions {
  display: flex;
  gap: 12px;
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

.btn:disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

.btn-secondary {
  background: #f5f7fa;
  color: #606266;
  border: 1px solid #dcdfe6;
}

.btn-secondary:hover:not(:disabled) {
  color: #409eff;
  border-color: #409eff;
}

.btn-danger {
  background: linear-gradient(135deg, #f56c6c 0%, #e45656 100%);
  color: white;
}

.btn-danger:hover {
  transform: translateY(-1px);
  box-shadow: 0 4px 12px rgba(245, 108, 108, 0.35);
}

.table-wrapper {
  overflow-x: auto;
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

.table td {
  vertical-align: middle;
}

.table tbody tr {
  cursor: pointer;
}

.table tbody tr:hover {
  background: #f0f5ff;
}

.empty-cell {
  text-align: center !important;
  padding: 40px 0 !important;
  color: #909399;
  cursor: default !important;
}

.user-cell {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 10px;
}

.user-avatar {
  width: 32px;
  height: 32px;
  font-size: 12px;
  background: linear-gradient(135deg, #667eea, #764ba2);
  border-radius: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  color: white;
  font-weight: 600;
  flex: none;
}

.action-type-tag {
  display: inline-block;
  padding: 4px 10px;
  border-radius: 12px;
  font-size: 12px;
}

.action-type-tag.login {
  background: rgba(64, 158, 255, 0.1);
  color: #409eff;
}

.action-type-tag.create {
  background: rgba(103, 194, 58, 0.1);
  color: #67c23a;
}

.action-type-tag.update {
  background: rgba(230, 162, 60, 0.1);
  color: #e6a23c;
}

.action-type-tag.delete {
  background: rgba(245, 108, 108, 0.1);
  color: #f56c6c;
}

.action-type-tag.import {
  background: rgba(114, 69, 209, 0.1);
  color: #7245d1;
}

.action-type-tag.export {
  background: rgba(0, 180, 180, 0.1);
  color: #00b4b4;
}

.action-type-tag.upload {
  background: rgba(250, 173, 20, 0.1);
  color: #faad14;
}

.action-type-tag.other {
  background: rgba(144, 147, 153, 0.1);
  color: #909399;
}

.log-target-text {
  display: inline-block;
  max-width: 320px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: middle;
}

.ip-code {
  font-size: 12px;
  color: #909399;
}

.time-cell {
  font-size: 13px;
  color: #909399;
}

.pagination {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
}

.pagination-info {
  font-size: 14px;
  color: #909399;
}

.pagination-btns {
  display: flex;
  gap: 8px;
  align-items: center;
}

.page-btn {
  min-width: 36px;
  height: 36px;
  padding: 0 8px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: white;
  cursor: pointer;
  display: flex;
  align-items: center;
  justify-content: center;
  transition: all 0.2s;
  font-size: 14px;
}

.page-btn:hover:not(:disabled) {
  border-color: #409eff;
  color: #409eff;
}

.page-btn.active {
  background: #409eff;
  border-color: #409eff;
  color: white;
}

.page-btn:disabled {
  opacity: 0.4;
  cursor: not-allowed;
}

.page-ellipsis {
  color: #909399;
  font-size: 13px;
}

/* 日志详情弹窗 */
.modal-overlay {
  position: fixed;
  top: 0;
  left: 0;
  right: 0;
  bottom: 0;
  background: rgba(0, 0, 0, 0.5);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 1000;
}

.modal {
  background: white;
  border-radius: 12px;
  width: 90%;
  max-width: 520px;
  max-height: 80vh;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.modal-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 20px 24px;
  border-bottom: 1px solid #e4e7ed;
}

.modal-title {
  font-size: 18px;
  font-weight: 600;
}

.modal-close {
  width: 32px;
  height: 32px;
  display: flex;
  align-items: center;
  justify-content: center;
  border: none;
  background: transparent;
  cursor: pointer;
  border-radius: 4px;
  font-size: 20px;
  color: #909399;
}

.modal-close:hover {
  background: #f5f7fa;
  color: #303133;
}

.modal-body {
  padding: 24px;
  max-height: calc(80vh - 140px);
  overflow-y: auto;
}

.modal-body.is-loading {
  opacity: 0.7;
}

.detail-row {
  display: flex;
  padding: 12px 0;
  border-bottom: 1px solid #f2f2f2;
}

.detail-row:last-child {
  border-bottom: none;
}

.detail-label {
  width: 100px;
  font-size: 13px;
  color: #909399;
  flex-shrink: 0;
}

.detail-value {
  font-size: 14px;
  color: #303133;
  word-break: break-all;
}

.detail-code {
  background: #f5f7fa;
  padding: 4px 8px;
  border-radius: 4px;
  font-size: 13px;
}

.detail-code.small {
  font-size: 12px;
}

@media (max-width: 768px) {
  .card-header {
    align-items: flex-start;
  }

  .search-input {
    width: 100%;
  }

  .pagination {
    flex-direction: column;
    gap: 12px;
    align-items: flex-start;
  }
}
</style>
