<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { portalApi } from '@/api/portal'
import { EMAIL_PATTERN, PASSWORD_MAX_LENGTH, PASSWORD_MIN_LENGTH } from '@/mock/auth'
import { useSiteStore } from '@/store/site'
import { useUserStore } from '@/store/user'

const router = useRouter()
const userStore = useUserStore()
const siteStore = useSiteStore()

const DEFAULT_AVATAR_TEXT = 'M'
const MAX_AVATAR_SIZE = 5 * 1024 * 1024
const AVATAR_OUTPUT_SIZE = 200

// 统计来自后端个人中心接口（P-M01）
const profileStats = computed(() => ({
  practiceCount: Number(userStore.profile?.stats?.practiceCount || 0),
  interviewCount: Number(userStore.profile?.stats?.interviewCount || 0),
  wrongQuestionCount: Number(userStore.profile?.stats?.wrongQuestionCount || 0),
  accuracyRate: Number(userStore.profile?.study?.accuracyRate || 0)
}))

function genderToCode(value: string): number {
  if (value === 'male') return 1
  if (value === 'female') return 2
  return 0
}

function genderFromCode(value: unknown): string {
  if (value === 1 || value === '1' || value === 'male') return 'male'
  if (value === 2 || value === '2' || value === 'female') return 'female'
  return 'unknown'
}

const profileForm = reactive({
  username: '',
  email: '',
  gender: 'unknown'
})

const passwordForm = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

const avatarUrl = ref('')
const avatarLoadFailed = ref(false)
const fileInputRef = ref<HTMLInputElement | null>(null)

/** 未自定义头像时回退系统设置里的默认头像 */
const displayAvatarUrl = computed(() => avatarUrl.value || siteStore.defaultAvatar || '')

const displayName = computed(() => String(userStore.profile?.username || profileForm.username || '学员'))
const phone = computed(() => String(userStore.profile?.phone || ''))

const avatarText = computed(() => {
  const name = displayName.value.trim()
  return name ? name.charAt(0).toUpperCase() : DEFAULT_AVATAR_TEXT
})

function syncFormFromProfile() {
  const profile = userStore.profile as Record<string, any> | null
  if (!profile) return
  profileForm.username = String(profile.username || '')
  profileForm.email = String(profile.email || '')
  profileForm.gender = genderFromCode(profile.gender)
  avatarUrl.value = typeof profile.avatar === 'string' ? profile.avatar : ''
}

onMounted(async () => {
  siteStore.load()
  syncFormFromProfile()
  try {
    await userStore.loadProfile(true)
    syncFormFromProfile()
  } catch {
    // 资料加载失败时保留已有登录态资料
  }
})

function triggerAvatarUpload() {
  fileInputRef.value?.click()
}

function handleAvatarChange(event: Event) {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return

  if (!['image/jpeg', 'image/png'].includes(file.type)) {
    ElMessage.warning('仅支持 JPG、PNG 格式的图片')
    return
  }
  if (file.size > MAX_AVATAR_SIZE) {
    ElMessage.warning('图片大小不能超过 5MB')
    return
  }

  const reader = new FileReader()
  reader.onload = () => {
    const result = typeof reader.result === 'string' ? reader.result : ''
    if (!result) return
    const image = new Image()
    image.onload = () => {
      // 前端居中裁剪为 200×200 圆形头像（圆形以外透明，输出 PNG），不限制原图宽高
      const sourceSize = Math.min(image.naturalWidth, image.naturalHeight)
      const sourceX = (image.naturalWidth - sourceSize) / 2
      const sourceY = (image.naturalHeight - sourceSize) / 2
      const canvas = document.createElement('canvas')
      canvas.width = AVATAR_OUTPUT_SIZE
      canvas.height = AVATAR_OUTPUT_SIZE
      const ctx = canvas.getContext('2d')
      if (!ctx) {
        ElMessage.warning('图片处理失败，请重试')
        return
      }
      ctx.beginPath()
      ctx.arc(AVATAR_OUTPUT_SIZE / 2, AVATAR_OUTPUT_SIZE / 2, AVATAR_OUTPUT_SIZE / 2, 0, Math.PI * 2)
      ctx.closePath()
      ctx.clip()
      ctx.drawImage(image, sourceX, sourceY, sourceSize, sourceSize, 0, 0, AVATAR_OUTPUT_SIZE, AVATAR_OUTPUT_SIZE)
      canvas.toBlob(async (blob) => {
        if (!blob) {
          ElMessage.warning('图片处理失败，请重试')
          return
        }
        try {
          const uploaded = await portalApi.uploadAvatar(blob, 'avatar.png')
          const updated = await portalApi.updateProfile({ avatar: uploaded.url })
          userStore.applyProfile(updated)
          avatarUrl.value = uploaded.url
          avatarLoadFailed.value = false
          ElMessage.success('头像修改成功')
        } catch {
          // 错误提示由请求拦截器统一处理
        }
      }, 'image/png')
    }
    image.onerror = () => ElMessage.warning('图片读取失败，请更换图片')
    image.src = result
  }
  reader.onerror = () => ElMessage.warning('图片读取失败，请重试')
  reader.readAsDataURL(file)
}

async function saveProfile() {
  const username = profileForm.username.trim()
  if (!username) {
    ElMessage.warning('请输入用户名')
    return
  }
  if (username.length > 20) {
    ElMessage.warning('用户名不能超过20个字符')
    return
  }

  const email = profileForm.email.trim()
  if (email && !EMAIL_PATTERN.test(email)) {
    ElMessage.warning('请输入正确的邮箱格式')
    return
  }

  try {
    const updated = await portalApi.updateProfile({
      nickname: username,
      email: email || null,
      gender: genderToCode(profileForm.gender),
      avatar: avatarUrl.value || null
    })
    userStore.applyProfile(updated)
    syncFormFromProfile()
    ElMessage.success('个人信息保存成功')
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}

async function submitPasswordChange() {
  if (!passwordForm.oldPassword) {
    ElMessage.warning('请输入原密码')
    return
  }
  if (!passwordForm.newPassword) {
    ElMessage.warning('请设置新密码')
    return
  }
  if (passwordForm.newPassword.length < PASSWORD_MIN_LENGTH || passwordForm.newPassword.length > PASSWORD_MAX_LENGTH) {
    ElMessage.warning(`新密码长度为${PASSWORD_MIN_LENGTH}-${PASSWORD_MAX_LENGTH}位`)
    return
  }
  if (passwordForm.newPassword === passwordForm.oldPassword) {
    ElMessage.warning('新密码不能与原密码相同')
    return
  }
  if (!passwordForm.confirmPassword) {
    ElMessage.warning('请再次输入新密码')
    return
  }
  if (passwordForm.newPassword !== passwordForm.confirmPassword) {
    ElMessage.warning('两次输入的密码不一致')
    return
  }

  try {
    await portalApi.updatePassword(passwordForm.oldPassword, passwordForm.newPassword)
    ElMessage.success('密码修改成功，请重新登录')
    userStore.clearSession()
    router.push('/login')
  } catch {
    // 错误提示由请求拦截器统一处理
  }
}
</script>

<template>
  <div class="profile-page">
    <div class="page-header">
      <div class="container">
        <div class="page-header-content">
          <div>
            <h1 class="page-title">个人中心</h1>
            <p class="page-subtitle">管理你的个人信息和账户设置</p>
          </div>
          <div class="breadcrumb">
            <router-link to="/">首页</router-link>
            <span>/</span>
            <span>个人中心</span>
          </div>
        </div>
      </div>
    </div>

    <div class="profile-container">
      <!-- 左侧用户卡片 -->
      <div class="user-card">
        <div class="user-avatar-large">
          <img
            v-if="displayAvatarUrl && !avatarLoadFailed"
            :src="displayAvatarUrl"
            alt="用户头像"
            @error="avatarLoadFailed = true"
          />
          <span v-else>{{ avatarText }}</span>
        </div>
        <h2 class="user-name">{{ displayName }}</h2>
        <span class="user-role">普通学员</span>
        <div class="user-stats">
          <div class="user-stat">
            <div class="user-stat-value">{{ profileStats.practiceCount }}</div>
            <div class="user-stat-label">做题数</div>
          </div>
          <div class="user-stat">
            <div class="user-stat-value">{{ profileStats.interviewCount }}</div>
            <div class="user-stat-label">面试数</div>
          </div>
          <div class="user-stat">
            <div class="user-stat-value">{{ profileStats.wrongQuestionCount }}</div>
            <div class="user-stat-label">错题数</div>
          </div>
        </div>
      </div>

      <!-- 右侧内容 -->
      <div class="profile-content">
        <!-- 基本信息 -->
        <div class="content-card">
          <div class="content-header">
            <h3 class="content-title">基本信息</h3>
          </div>
          <div class="content-body">
            <div class="avatar-upload">
              <div class="avatar-preview">
                <img
                  v-if="displayAvatarUrl && !avatarLoadFailed"
                  :src="displayAvatarUrl"
                  alt="头像预览"
                  @error="avatarLoadFailed = true"
                />
                <span v-else>{{ avatarText }}</span>
              </div>
              <div class="avatar-info">
                <h4>修改头像</h4>
                <p>支持 JPG、PNG 格式，最大 5MB，上传后自动裁剪为 200×200 圆形头像</p>
                <input
                  ref="fileInputRef"
                  class="avatar-file-input"
                  type="file"
                  accept="image/jpeg,image/png"
                  @change="handleAvatarChange"
                />
                <button type="button" class="btn btn-secondary btn-sm" @click="triggerAvatarUpload">
                  上传头像
                </button>
              </div>
            </div>

            <div style="margin-top: 24px">
              <div class="form-row">
                <div class="form-item">
                  <label for="profile-username">用户名</label>
                  <input
                    id="profile-username"
                    v-model="profileForm.username"
                    type="text"
                    maxlength="20"
                    placeholder="请输入用户名"
                  />
                </div>
                <div class="form-item">
                  <label for="profile-phone">手机号</label>
                  <input id="profile-phone" type="text" :value="phone" class="readonly" readonly />
                </div>
              </div>
              <div class="form-row">
                <div class="form-item">
                  <label for="profile-email">邮箱</label>
                  <input
                    id="profile-email"
                    v-model.trim="profileForm.email"
                    type="email"
                    placeholder="请输入邮箱"
                  />
                </div>
                <div class="form-item">
                  <label for="profile-gender">性别</label>
                  <select id="profile-gender" v-model="profileForm.gender">
                    <option value="male">男</option>
                    <option value="female">女</option>
                    <option value="unknown">保密</option>
                  </select>
                </div>
              </div>
              <div class="form-item" style="text-align: right; margin-top: 20px">
                <button type="button" class="btn btn-primary" @click="saveProfile">保存修改</button>
              </div>
            </div>
          </div>
        </div>

        <!-- 学习数据 -->
        <div class="content-card">
          <div class="content-header">
            <h3 class="content-title">学习数据</h3>
          </div>
          <div class="content-body">
            <div class="learning-grid">
              <div class="learning-item">
                <div class="learning-icon">📚</div>
                <div class="learning-value">{{ profileStats.practiceCount }}</div>
                <div class="learning-label">已完成题目</div>
              </div>
              <div class="learning-item">
                <div class="learning-icon">✅</div>
                <div class="learning-value">{{ profileStats.accuracyRate }}%</div>
                <div class="learning-label">正确率</div>
              </div>
              <div class="learning-item">
                <div class="learning-icon">🤖</div>
                <div class="learning-value">{{ profileStats.interviewCount }}</div>
                <div class="learning-label">AI面试次数</div>
              </div>
            </div>
          </div>
        </div>

        <!-- 修改密码 -->
        <div class="content-card">
          <div class="content-header">
            <h3 class="content-title">修改密码</h3>
          </div>
          <div class="content-body">
            <p class="password-hint">修改成功后需使用新密码重新登录</p>
            <form @submit.prevent="submitPasswordChange">
              <div class="form-row">
                <div class="form-item">
                  <label for="old-password">原密码</label>
                  <input
                    id="old-password"
                    v-model="passwordForm.oldPassword"
                    type="password"
                    placeholder="请输入原密码"
                    autocomplete="current-password"
                    maxlength="20"
                  />
                </div>
                <div class="form-item">
                  <label for="new-password">新密码</label>
                  <input
                    id="new-password"
                    v-model="passwordForm.newPassword"
                    type="password"
                    placeholder="请输入新密码（6-20位）"
                    autocomplete="new-password"
                    maxlength="20"
                  />
                </div>
              </div>
              <div class="form-item">
                <label for="confirm-password">确认新密码</label>
                <input
                  id="confirm-password"
                  v-model="passwordForm.confirmPassword"
                  type="password"
                  placeholder="请再次输入新密码"
                  autocomplete="new-password"
                  maxlength="20"
                />
              </div>
              <div class="form-item" style="text-align: right; margin-top: 20px">
                <button type="submit" class="btn btn-primary">修改密码</button>
              </div>
            </form>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
.profile-container {
  display: grid;
  grid-template-columns: 280px 1fr;
  gap: 24px;
  padding: 40px 20px;
  max-width: 1200px;
  margin: 0 auto;
}

/* 左侧用户信息卡 */
.user-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  padding: 32px;
  text-align: center;
  height: fit-content;
  position: sticky;
  top: 100px;
}

.user-avatar-large {
  width: 100px;
  height: 100px;
  border-radius: 50%;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 42px;
  color: white;
  font-weight: 700;
  margin: 0 auto 16px;
  overflow: hidden;
}

.user-name {
  font-size: 20px;
  font-weight: 600;
  color: var(--text-primary);
  margin-bottom: 8px;
}

.user-role {
  display: inline-block;
  padding: 4px 12px;
  background: rgba(64, 158, 255, 0.1);
  color: var(--primary-color);
  border-radius: var(--radius-round);
  font-size: 12px;
  margin-bottom: 20px;
}

.user-stats {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 12px;
  padding-top: 20px;
  border-top: 1px solid var(--border-light);
}

.user-stat {
  text-align: center;
}

.user-stat-value {
  font-size: 22px;
  font-weight: 700;
  color: var(--primary-color);
}

.user-stat-label {
  font-size: 12px;
  color: var(--text-secondary);
}

/* 右侧内容区 */
.profile-content {
  display: flex;
  flex-direction: column;
  gap: 24px;
}

.content-card {
  background: white;
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-sm);
  overflow: hidden;
}

.content-header {
  padding: 20px 24px;
  border-bottom: 1px solid var(--border-light);
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.content-title {
  font-size: 18px;
  font-weight: 600;
  color: var(--text-primary);
}

.content-body {
  padding: 24px;
}

/* 表单样式 */
.form-row {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 20px;
}

.form-item {
  margin-bottom: 20px;
}

.form-item:last-child {
  margin-bottom: 0;
}

.form-item label {
  display: block;
  font-size: 14px;
  font-weight: 500;
  color: var(--text-regular);
  margin-bottom: 8px;
}

.form-item input,
.form-item select {
  width: 100%;
  padding: 10px 16px;
  border: 1px solid var(--border-color);
  border-radius: var(--radius-md);
  font-size: 14px;
  transition: var(--transition);
  background: white;
}

.form-item input:focus,
.form-item select:focus {
  outline: none;
  border-color: var(--primary-color);
  box-shadow: 0 0 0 3px rgba(64, 158, 255, 0.1);
}

.form-item .readonly {
  background: var(--bg-color);
  color: var(--text-secondary);
  cursor: not-allowed;
}

/* 头像上传 */
.avatar-upload {
  display: flex;
  align-items: center;
  gap: 20px;
  padding: 20px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
}

.avatar-preview {
  width: 80px;
  height: 80px;
  border-radius: 50%;
  background: linear-gradient(135deg, #667eea 0%, #764ba2 100%);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 36px;
  color: white;
  flex-shrink: 0;
  overflow: hidden;
}

.avatar-preview img,
.user-avatar-large img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.avatar-file-input {
  display: none;
}

.avatar-info h4 {
  font-size: 14px;
  margin-bottom: 4px;
}

.avatar-info p {
  font-size: 12px;
  color: var(--text-secondary);
  margin-bottom: 12px;
}

/* 学习数据 */
.learning-grid {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: 16px;
}

.learning-item {
  text-align: center;
  padding: 20px;
  background: var(--bg-color);
  border-radius: var(--radius-md);
}

.learning-icon {
  font-size: 28px;
  margin-bottom: 8px;
}

.learning-value {
  font-size: 24px;
  font-weight: 700;
  color: var(--text-primary);
  margin-bottom: 4px;
}

.learning-label {
  font-size: 13px;
  color: var(--text-secondary);
}

.password-hint {
  font-size: 12px;
  color: var(--text-secondary);
  margin-bottom: 16px;
}

@media (max-width: 1024px) {
  .profile-container {
    grid-template-columns: 1fr;
  }

  .user-card {
    position: static;
  }

  .form-row {
    grid-template-columns: 1fr;
  }

  .learning-grid {
    grid-template-columns: repeat(2, 1fr);
  }
}
</style>
