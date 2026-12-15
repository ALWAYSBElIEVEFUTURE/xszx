<script setup lang="ts">
import { ref, watch } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps<{
  currentPage: number
  totalPages: number
}>()

const emit = defineEmits<{
  (e: 'jump', page: number): void
}>()

const jumpPage = ref<number | ''>(props.currentPage)

watch(
  () => props.currentPage,
  (page) => {
    jumpPage.value = page
  }
)

function handleJump() {
  const target = Number(jumpPage.value)
  if (!Number.isInteger(target) || target < 1 || target > props.totalPages) {
    ElMessage.warning(`请输入 1-${props.totalPages} 之间的页码`)
    return
  }
  if (target === props.currentPage) return
  emit('jump', target)
}
</script>

<template>
  <span v-if="totalPages > 5" class="page-jump">
    <span class="page-jump-label">前往</span>
    <input
      v-model.number="jumpPage"
      class="page-jump-input"
      type="number"
      min="1"
      :max="totalPages"
      aria-label="跳转页码"
      @keyup.enter="handleJump"
    />
    <span class="page-jump-label">页</span>
    <button class="page-jump-btn" type="button" @click="handleJump">⏩ 跳转</button>
  </span>
</template>

<style scoped>
.page-jump {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  margin-left: 4px;
  padding-left: 12px;
  border-left: 1px solid #e4e7ed;
  font-size: 13px;
  color: #606266;
}

.page-jump-label {
  white-space: nowrap;
}

.page-jump-input {
  width: 58px;
  height: 36px;
  padding: 0 6px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  text-align: center;
  font-size: 14px;
  color: #303133;
  outline: none;
  transition: border-color 0.2s;
  box-sizing: border-box;
  font-family: inherit;
  -moz-appearance: textfield;
  appearance: textfield;
  background: white;
}

.page-jump-input::-webkit-outer-spin-button,
.page-jump-input::-webkit-inner-spin-button {
  -webkit-appearance: none;
  margin: 0;
}

.page-jump-input:focus {
  border-color: #409eff;
}

.page-jump-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 36px;
  padding: 0 12px;
  border: 1px solid #dcdfe6;
  border-radius: 6px;
  background: #f5f7fa;
  color: #606266;
  font-size: 12px;
  font-weight: 500;
  cursor: pointer;
  white-space: nowrap;
  transition: all 0.2s;
  font-family: inherit;
}

.page-jump-btn:hover {
  color: #409eff;
  border-color: #409eff;
  background: white;
}
</style>
