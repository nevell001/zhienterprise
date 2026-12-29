<template>
  <div class="app-container">
    <el-card v-if="isProduction">
      <el-result
        icon="warning"
        title="系统接口已禁用"
        sub-title="在生产环境下，系统接口（Swagger）已禁用以确保系统安全"
      >
        <template #extra>
          <el-button type="primary" @click="goToDevEnvironment">前往开发环境</el-button>
        </template>
      </el-result>
    </el-card>
    <i-frame v-else v-model:src="url" />
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import iFrame from '@/components/iFrame/index.vue'
import { getApiBaseUrl } from '@/utils/index'

// 检测是否为生产环境。
// 只看 VITE_APP_ENV 时它恒为 undefined（项目 .env 只有 VITE_ 前缀，没有 VUE_APP_*），
// 原先靠 compose 注入 VUE_APP_ENV 也无效——那是运行期环境变量，而 import.meta.env 是构建期的。
// 实际可靠信号是 Vite 的 MODE：build:prod 走 production 模式。
const isProduction = computed(() => import.meta.env?.MODE === 'production')

// 使用统一的 API 基址（会把 Docker 容器名 zhi-admin 映射为宿主机可访问的 localhost）
const url = ref(`${getApiBaseUrl()}/swagger-ui/index.html`)

// 前往开发环境
const goToDevEnvironment = () => {
  window.open('http://localhost:3000/admin/tool/swagger', '_blank')
}
</script>
