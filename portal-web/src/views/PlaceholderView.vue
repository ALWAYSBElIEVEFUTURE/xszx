<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()
const title = computed(() => route.meta.title || '页面')
</script>

<template>
  <div class="page-container">
    <el-card shadow="never" class="placeholder">
      <h2>{{ title }}</h2>
      <p>基础工程已就绪，该模块的业务功能将在后续开发中接入。</p>
    </el-card>
  </div>
</template>

<style scoped>
.placeholder {
  text-align: center;
  padding: 64px 24px;
}

.placeholder h2 {
  margin-bottom: 12px;
  font-size: 24px;
}

.placeholder p {
  color: var(--text-secondary);
}
</style>
