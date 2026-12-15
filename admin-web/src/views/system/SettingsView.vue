<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { authApi } from '@/api/auth'
import { settingsApi, type SystemSetting } from '@/api/settings'
import { useSettingsStore } from '@/store/settings'

type ImageField = 'logo' | 'avatar'

const MAX_IMAGE_SIZE = 10 * 1024 * 1024
const ALLOWED_IMAGE_TYPES = ['image/jpeg', 'image/png']
const SITE_NAME_MAX_LENGTH = 50
const SITE_DESCRIPTION_MAX_LENGTH = 1000

const settingsStore = useSettingsStore()

const form = reactive({
  siteName: '',
  siteDescription: '',
  logoUrl: '',
  defaultAvatar: ''
})

const loading = ref(false)
const loadError = ref(false)
const saving = ref(false)
const resetting = ref(false)
const uploadingLogo = ref(false)
const uploadingAvatar = ref(false)
const siteNameError = ref('')

const logoInputRef = ref<HTMLInputElement | null>(null)
const avatarInputRef = ref<HTMLInputElement | null>(null)

function applySetting(setting: SystemSetting) {
  form.siteName = setting.siteName ?? ''
  form.siteDescription = setting.siteDescription ?? ''
  form.logoUrl = setting.logoUrl ?? ''
  form.defaultAvatar = setting.defaultAvatar ?? ''
  // 同步全局设置状态，保存/重置后侧边栏 Logo 与平台名称立即刷新
  settingsStore.apply(setting)
}

function validateSiteName(): string {
  const name = form.siteName.trim()
  if (!name) return '请输入平台名称'
  if (name.length > SITE_NAME_MAX_LENGTH) return `平台名称不能超过${SITE_NAME_MAX_LENGTH}个字符`
  return ''
}

function handleSiteNameBlur() {
  siteNameError.value = validateSiteName()
}

async function loadSettings() {
  loading.value = true
  loadError.value = false
  try {
    const setting = await settingsApi.get()
    applySetting(setting)
    siteNameError.value = ''
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function openFilePicker(field: ImageField) {
  if (isBusy()) return
  if (field === 'logo') {
    logoInputRef.value?.click()
  } else {
    avatarInputRef.value?.click()
  }
}

function isBusy(): boolean {
  return loading.value || saving.value || resetting.value || uploadingLogo.value || uploadingAvatar.value
}

function isAllowedImage(file: File): boolean {
  return ALLOWED_IMAGE_TYPES.includes(file.type) || /\.(jpe?g|png)$/i.test(file.name)
}

async function handleFileChange(field: ImageField, event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  // 清空 input，保证再次选择同一文件也能触发 change
  input.value = ''
  if (!file) return

  const uploadingRef = field === 'logo' ? uploadingLogo : uploadingAvatar
  if (uploadingRef.value) return

  if (!isAllowedImage(file)) {
    ElMessage.error('仅支持 JPG/PNG 格式的图片')
    return
  }
  if (file.size > MAX_IMAGE_SIZE) {
    ElMessage.error('图片大小不能超过 10MB')
    return
  }

  uploadingRef.value = true
  try {
    const { url } = await authApi.uploadImage(file)
    if (field === 'logo') {
      form.logoUrl = url
      ElMessage.success('Logo 上传成功')
    } else {
      form.defaultAvatar = url
      ElMessage.success('默认头像上传成功')
    }
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    uploadingRef.value = false
  }
}

function handleRemoveImage(field: ImageField) {
  if (isBusy()) return
  if (field === 'logo') {
    form.logoUrl = ''
  } else {
    form.defaultAvatar = ''
  }
  ElMessage.info('图片已移除，保存后生效')
}

async function handleSave() {
  const error = validateSiteName()
  siteNameError.value = error
  if (error) {
    ElMessage.warning(error)
    return
  }
  if (saving.value) return

  saving.value = true
  try {
    const updated = await settingsApi.update({
      siteName: form.siteName.trim(),
      siteDescription: form.siteDescription,
      logoUrl: form.logoUrl || null,
      defaultAvatar: form.defaultAvatar || null
    })
    applySetting(updated)
    ElMessage.success('基本信息已保存')
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    saving.value = false
  }
}

async function handleReset() {
  if (resetting.value) return
  try {
    await ElMessageBox.confirm(
      '确定要恢复默认设置吗？平台名称将重置为「云枢智学」，平台描述、Logo 与默认头像将被清空。',
      '确认重置',
      {
        confirmButtonText: '确定重置',
        cancelButtonText: '取消',
        type: 'warning'
      }
    )
  } catch {
    return
  }

  resetting.value = true
  try {
    const updated = await settingsApi.reset()
    applySetting(updated)
    siteNameError.value = ''
    ElMessage.success('已恢复默认设置')
  } catch {
    // 错误提示由请求拦截器统一处理
  } finally {
    resetting.value = false
  }
}

onMounted(() => {
  loadSettings()
})
</script>

<template>
  <div class="settings-page">
    <div class="settings-panel">
      <div class="settings-panel-body">
        <div class="panel-title">基本信息设置</div>
        <div class="panel-desc">配置平台的基本信息与展示内容</div>

        <div v-if="loading" class="settings-state">加载中...</div>
        <div v-else-if="loadError" class="settings-state">
          <span>设置加载失败，请稍后重试</span>
          <button class="btn btn-secondary" type="button" @click="loadSettings">🔄 重新加载</button>
        </div>

        <template v-else>
          <div class="form-group">
            <div class="form-label">平台名称</div>
            <div class="form-control">
              <input
                v-model="form.siteName"
                type="text"
                class="form-input"
                :class="{ 'is-error': siteNameError }"
                :maxlength="SITE_NAME_MAX_LENGTH"
                placeholder="请输入平台名称"
                @input="siteNameError = ''"
                @blur="handleSiteNameBlur"
              />
              <div v-if="siteNameError" class="form-error">{{ siteNameError }}</div>
              <div v-else class="form-hint">显示在浏览器标题和页面Logo旁的名称</div>
            </div>
          </div>

          <div class="form-group">
            <div class="form-label">平台描述</div>
            <div class="form-control">
              <textarea
                v-model="form.siteDescription"
                class="form-textarea"
                :maxlength="SITE_DESCRIPTION_MAX_LENGTH"
                placeholder="请输入平台描述"
              ></textarea>
            </div>
          </div>

          <div class="form-group">
            <div class="form-label">
              Logo
              <div class="label-desc">建议尺寸 256x256px</div>
            </div>
            <div class="form-control">
              <div class="file-upload-wrapper">
                <div class="file-preview">
                  <img v-if="form.logoUrl" :src="form.logoUrl" alt="平台 Logo 预览" />
                  <span v-else class="brand-mark logo-placeholder" aria-hidden="true"></span>
                </div>
                <div class="file-upload-actions">
                  <div class="file-upload-buttons">
                    <button
                      class="file-upload-btn"
                      type="button"
                      :disabled="isBusy()"
                      @click="openFilePicker('logo')"
                    >
                      {{ uploadingLogo ? '⏳ 上传中...' : form.logoUrl ? '🖼️ 更换图片' : '📁 选择文件' }}
                    </button>
                    <button
                      v-if="form.logoUrl"
                      class="file-upload-btn file-remove-btn"
                      type="button"
                      :disabled="isBusy()"
                      @click="handleRemoveImage('logo')"
                    >
                      🗑️ 移除图片
                    </button>
                  </div>
                  <div class="form-hint">
                    <template v-if="form.logoUrl">支持 JPG/PNG，大小不超过 10MB</template>
                    <template v-else>
                      暂未设置 Logo，建议尺寸 256×256px，支持 JPG/PNG，大小不超过 10MB
                    </template>
                  </div>
                </div>
              </div>
              <input
                ref="logoInputRef"
                type="file"
                accept="image/jpeg,image/png"
                class="hidden-file-input"
                @change="handleFileChange('logo', $event)"
              />
            </div>
          </div>

          <div class="form-group">
            <div class="form-label">
              默认头像
              <div class="label-desc">用户未设置头像时显示</div>
            </div>
            <div class="form-control">
              <div class="file-upload-wrapper">
                <div class="file-preview file-preview-round">
                  <img v-if="form.defaultAvatar" :src="form.defaultAvatar" alt="默认头像预览" />
                  <span v-else class="avatar-placeholder">👤</span>
                </div>
                <div class="file-upload-actions">
                  <div class="file-upload-buttons">
                    <button
                      class="file-upload-btn"
                      type="button"
                      :disabled="isBusy()"
                      @click="openFilePicker('avatar')"
                    >
                      {{ uploadingAvatar ? '⏳ 上传中...' : form.defaultAvatar ? '🖼️ 更换图片' : '📁 选择文件' }}
                    </button>
                    <button
                      v-if="form.defaultAvatar"
                      class="file-upload-btn file-remove-btn"
                      type="button"
                      :disabled="isBusy()"
                      @click="handleRemoveImage('avatar')"
                    >
                      🗑️ 移除图片
                    </button>
                  </div>
                  <div class="form-hint">
                    <template v-if="form.defaultAvatar">支持 JPG/PNG，大小不超过 10MB</template>
                    <template v-else>
                      暂未设置默认头像，支持 JPG/PNG，大小不超过 10MB
                    </template>
                  </div>
                </div>
              </div>
              <input
                ref="avatarInputRef"
                type="file"
                accept="image/jpeg,image/png"
                class="hidden-file-input"
                @change="handleFileChange('avatar', $event)"
              />
            </div>
          </div>
        </template>
      </div>

      <div class="settings-panel-footer">
        <button
          v-permission="'system:setting'"
          class="btn btn-secondary"
          type="button"
          :disabled="isBusy()"
          @click="handleReset"
        >
          {{ resetting ? '⏳ 重置中...' : '🔄 重置' }}
        </button>
        <button
          v-permission="'system:setting'"
          class="btn btn-primary"
          type="button"
          :disabled="isBusy()"
          @click="handleSave"
        >
          {{ saving ? '⏳ 保存中...' : '💾 保存设置' }}
        </button>
      </div>
    </div>
  </div>
</template>

<style scoped>
.settings-page {
  color: #303133;
}

/* 卡片主体 */
.settings-panel {
  background: white;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.06);
  margin-bottom: 24px;
}

.settings-panel-body {
  padding: 28px 32px;
}

.settings-panel-footer {
  padding: 16px 32px;
  border-top: 1px solid #e4e7ed;
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

.panel-title {
  font-size: 16px;
  font-weight: 600;
  color: #303133;
  margin-bottom: 4px;
}

.panel-desc {
  font-size: 13px;
  color: #909399;
  margin-bottom: 24px;
}

.settings-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 16px;
  padding: 48px 0;
  font-size: 14px;
  color: #909399;
}

/* 表单 */
.form-group {
  display: flex;
  align-items: flex-start;
  gap: 20px;
  margin-bottom: 24px;
}

.form-group:last-child {
  margin-bottom: 0;
}

.form-label {
  width: 140px;
  font-size: 14px;
  font-weight: 500;
  color: #303133;
  padding-top: 10px;
  flex-shrink: 0;
}

.form-label .label-desc {
  font-size: 12px;
  color: #909399;
  font-weight: normal;
  margin-top: 4px;
}

.form-control {
  flex: 1;
  min-width: 0;
}

.form-input {
  width: 100%;
  max-width: 400px;
  padding: 10px 16px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  transition: border-color 0.2s;
  box-sizing: border-box;
}

.form-input:focus {
  outline: none;
  border-color: #409eff;
}

.form-input.is-error {
  border-color: #f56c6c;
}

.form-textarea {
  width: 100%;
  max-width: 500px;
  min-height: 100px;
  padding: 12px 16px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 14px;
  font-family: inherit;
  resize: vertical;
  box-sizing: border-box;
}

.form-textarea:focus {
  outline: none;
  border-color: #409eff;
}

.form-hint {
  font-size: 12px;
  color: #909399;
  margin-top: 6px;
}

.form-error {
  font-size: 12px;
  color: #f56c6c;
  margin-top: 6px;
}

/* 图片上传 */
.file-upload-wrapper {
  display: flex;
  align-items: center;
  gap: 16px;
}

.file-preview {
  width: 80px;
  height: 80px;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 32px;
  background: #f5f7fa;
  overflow: hidden;
  flex: none;
}

.file-preview-round {
  border-radius: 50%;
}

.file-preview img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.logo-placeholder {
  font-size: 40px;
}

.avatar-placeholder {
  line-height: 1;
}

.file-upload-actions {
  min-width: 0;
}

.file-upload-buttons {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.file-upload-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 16px;
  background: #f5f7fa;
  border: 1px solid #dcdfe6;
  border-radius: 8px;
  font-size: 13px;
  color: #606266;
  cursor: pointer;
  transition: all 0.2s;
}

.file-upload-btn:hover:not(:disabled) {
  border-color: #409eff;
  color: #409eff;
}

.file-upload-btn:disabled {
  opacity: 0.65;
  cursor: not-allowed;
}

.file-remove-btn:hover:not(:disabled) {
  border-color: #f56c6c;
  color: #f56c6c;
}

.hidden-file-input {
  display: none;
}

/* 按钮 */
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

.btn-primary {
  background: linear-gradient(135deg, #409eff 0%, #337ecc 100%);
  color: white;
}

.btn-primary:hover:not(:disabled) {
  transform: translateY(-1px);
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

@media (max-width: 768px) {
  .settings-panel-body {
    padding: 20px;
  }

  .settings-panel-footer {
    padding: 16px 20px;
  }

  .form-group {
    flex-direction: column;
    gap: 8px;
  }

  .form-label {
    width: auto;
    padding-top: 0;
  }
}
</style>
