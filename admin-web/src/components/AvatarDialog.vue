<script setup lang="ts">
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { authApi, type AdminProfile } from '@/api/auth'
import { ApiError } from '@/api/http'
import { useUserStore } from '@/store/user'
import { useSettingsStore } from '@/store/settings'

const props = defineProps<{ modelValue: boolean }>()
const emit = defineEmits<{
  (event: 'update:modelValue', value: boolean): void
  (event: 'updated', profile: AdminProfile): void
}>()

const MAX_FILE_SIZE = 10 * 1024 * 1024
const ALLOWED_TYPES = ['image/jpeg', 'image/png']

const userStore = useUserStore()
const settingsStore = useSettingsStore()
const fileInput = ref<HTMLInputElement | null>(null)
const selectedFile = ref<File | null>(null)
const previewUrl = ref('')
const errorMessage = ref('')
const uploading = ref(false)
const resetting = ref(false)

const currentAvatar = computed(() => userStore.profile?.avatar || settingsStore.defaultAvatar || '')
const avatarInitial = computed(() => ((userStore.profile?.account || 'A').charAt(0) || 'A').toUpperCase())
const displayAvatar = computed(() => previewUrl.value || currentAvatar.value)

function revokePreview() {
  if (previewUrl.value) {
    URL.revokeObjectURL(previewUrl.value)
    previewUrl.value = ''
  }
}

function resetState() {
  revokePreview()
  selectedFile.value = null
  errorMessage.value = ''
  if (fileInput.value) fileInput.value.value = ''
}

function close() {
  if (uploading.value || resetting.value) return
  emit('update:modelValue', false)
}

function openFilePicker() {
  fileInput.value?.click()
}

function handleFileChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  errorMessage.value = ''
  if (!file) return
  if (!ALLOWED_TYPES.includes(file.type)) {
    errorMessage.value = '仅支持 JPG/PNG 格式的图片'
    input.value = ''
    return
  }
  if (file.size > MAX_FILE_SIZE) {
    errorMessage.value = '图片大小不能超过 10MB'
    input.value = ''
    return
  }
  revokePreview()
  const url = URL.createObjectURL(file)
  const image = new Image()
  image.onload = () => {
    previewUrl.value = url
    selectedFile.value = file
  }
  image.onerror = () => {
    URL.revokeObjectURL(url)
    errorMessage.value = '图片文件已损坏或格式不正确'
    input.value = ''
  }
  image.src = url
}

async function handleUpload() {
  if (uploading.value || resetting.value) return
  if (!selectedFile.value) {
    errorMessage.value = '请先选择一张图片'
    return
  }
  errorMessage.value = ''
  uploading.value = true
  try {
    const { url } = await authApi.uploadImage(selectedFile.value)
    const profile = await authApi.updateAvatar(url)
    userStore.setProfile(profile)
    emit('updated', profile)
    ElMessage.success('头像已更新')
    emit('update:modelValue', false)
  } catch (error) {
    errorMessage.value = error instanceof ApiError ? error.message : '头像上传失败，请稍后重试'
  } finally {
    uploading.value = false
  }
}

async function handleReset() {
  if (uploading.value || resetting.value) return
  errorMessage.value = ''
  resetting.value = true
  try {
    const profile = await authApi.updateAvatar(null)
    userStore.setProfile(profile)
    emit('updated', profile)
    ElMessage.success('已恢复默认头像')
    emit('update:modelValue', false)
  } catch (error) {
    errorMessage.value = error instanceof ApiError ? error.message : '操作失败，请稍后重试'
  } finally {
    resetting.value = false
  }
}

watch(
  () => props.modelValue,
  (visible) => {
    if (visible) {
      resetState()
    } else {
      revokePreview()
    }
  }
)

onBeforeUnmount(() => {
  revokePreview()
})
</script>

<template>
  <div v-if="modelValue" class="modal-overlay active" @click.self="close">
    <div class="modal">
      <div class="modal-header">
        <h3 class="modal-title">更换头像</h3>
        <button class="modal-close" type="button" @click="close">×</button>
      </div>
      <div class="modal-body">
        <div class="avatar-preview-wrap">
          <div class="avatar-preview">
            <img v-if="displayAvatar" :src="displayAvatar" alt="头像预览" />
            <span v-else>{{ avatarInitial }}</span>
          </div>
          <p class="avatar-hint">支持 JPG/PNG，大小不超过 10MB，建议 256×256</p>
        </div>

        <input
          ref="fileInput"
          type="file"
          accept="image/jpeg,image/png"
          class="file-input"
          @change="handleFileChange"
        />

        <div class="avatar-actions">
          <button class="btn btn-secondary" type="button" @click="openFilePicker">
            📁 选择图片
          </button>
          <span v-if="selectedFile" class="selected-name">{{ selectedFile.name }}</span>
          <span v-else class="selected-name muted">尚未选择新的图片</span>
        </div>

        <div v-if="errorMessage" class="avatar-error">⚠️ {{ errorMessage }}</div>
      </div>
      <div class="modal-footer">
        <button class="btn btn-secondary" type="button" :disabled="uploading || resetting" @click="handleReset">
          {{ resetting ? '⏳ 恢复中...' : '🔄 恢复默认头像' }}
        </button>
        <div class="footer-right">
          <button class="btn btn-secondary" type="button" :disabled="uploading || resetting" @click="close">
            ✕ 取消
          </button>
          <button class="btn btn-primary" type="button" :disabled="uploading || resetting" @click="handleUpload">
            {{ uploading ? '⏳ 上传中...' : '☁️ 上传并保存' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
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
  max-width: 460px;
  max-height: 85vh;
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
  color: #303133;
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
  overflow-y: auto;
}

.avatar-preview-wrap {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin-bottom: 20px;
}

.avatar-preview {
  width: 96px;
  height: 96px;
  border-radius: 50%;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  color: white;
  font-size: 36px;
  font-weight: 600;
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  box-shadow: 0 4px 16px rgba(102, 126, 234, 0.3);
}

.avatar-preview img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.avatar-hint {
  margin-top: 12px;
  font-size: 12px;
  color: #909399;
  text-align: center;
}

.file-input {
  display: none;
}

.avatar-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.selected-name {
  font-size: 13px;
  color: #606266;
  word-break: break-all;
}

.selected-name.muted {
  color: #909399;
}

.avatar-error {
  margin-top: 14px;
  padding: 10px 14px;
  border-radius: 8px;
  background: rgba(245, 108, 108, 0.1);
  border: 1px solid rgba(245, 108, 108, 0.3);
  color: #f56c6c;
  font-size: 13px;
}

.modal-footer {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 16px 24px;
  border-top: 1px solid #e4e7ed;
  flex-wrap: wrap;
}

.footer-right {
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
}

.btn:disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

.btn-primary {
  background: linear-gradient(135deg, #409eff 0%, #337ecc 100%);
  color: white;
}

.btn-primary:hover:not(:disabled) {
  box-shadow: 0 4px 12px rgba(64, 158, 255, 0.4);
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
</style>
