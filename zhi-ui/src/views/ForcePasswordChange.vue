<template>
  <SiteLayout>
    <div class="ent-auth-page tpl-site">
      <section class="ent-auth-card ent-auth-card--wide">
        <router-link to="/" class="ent-auth-brand">
          <img
            v-if="brandLogo"
            :src="brandLogo"
            class="ent-brand-logo"
            :alt="brandName"
            loading="lazy"
          />
          <span v-else class="ent-brand-mark">{{ brandInitial }}</span>
          <span class="ent-brand-name">{{ brandName }}</span>
        </router-link>

        <div class="ent-auth-head">
          <span class="ent-auth-eyebrow">账号安全</span>
          <h2>请修改默认密码</h2>
          <p class="ent-auth-sub">
            当前账号仍在使用公开默认口令，首次登录必须先设置新密码，修改后需重新登录。
          </p>
        </div>

        <el-form
          ref="formRef"
          :model="form"
          :rules="rules"
          class="ent-auth-form"
          label-position="top"
          @submit.prevent
        >
          <el-form-item prop="oldPassword">
            <el-input
              v-model="form.oldPassword"
              type="password"
              placeholder="当前密码"
              show-password
              clearable
              autocomplete="current-password"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item prop="newPassword">
            <el-input
              v-model="form.newPassword"
              type="password"
              placeholder="新密码（8-20 位，同时包含字母和数字）"
              show-password
              clearable
              autocomplete="new-password"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item prop="confirmPassword">
            <el-input
              v-model="form.confirmPassword"
              type="password"
              placeholder="确认新密码"
              show-password
              clearable
              autocomplete="new-password"
            >
              <template #prefix>
                <el-icon><Lock /></el-icon>
              </template>
            </el-input>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="loading" class="ent-auth-submit" @click="submit">
              修改密码并重新登录
            </el-button>
          </el-form-item>
        </el-form>

        <div class="force-footer">
          <el-button link type="primary" @click="logoutAndExit">退出登录</el-button>
        </div>
      </section>
    </div>
  </SiteLayout>
</template>

<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import type { FormInstance, FormRules } from 'element-plus'
import { Lock } from '@element-plus/icons-vue'
import { ElMessage } from '@/plugins/element-plus-service'
import SiteLayout from '@/components/SiteLayout.vue'
import { useAuthBrand } from '@/composables/useAuthBrand'
import { useUserStore } from '@/stores/user'
import { updateProfilePassword } from '@/api/system/user'

const router = useRouter()
const userStore = useUserStore()
const { brandName, brandLogo, brandInitial } = useAuthBrand()

const formRef = ref<FormInstance>()
const loading = ref(false)
const form = reactive({
  oldPassword: '',
  newPassword: '',
  confirmPassword: ''
})

const validateNewPassword = (_rule: any, value: string, callback: (e?: Error) => void) => {
  if (!value) {
    callback(new Error('请输入新密码'))
  } else if (value.length < 8 || value.length > 20) {
    callback(new Error('密码长度必须介于8和20之间'))
  } else if (/\s/.test(value)) {
    callback(new Error('密码不能包含空白字符'))
  } else if (!/[A-Za-z]/.test(value) || !/\d/.test(value)) {
    callback(new Error('密码必须同时包含字母和数字'))
  } else if (value === form.oldPassword) {
    callback(new Error('新密码不能与当前密码相同'))
  } else {
    callback()
  }
}

const validateConfirmPassword = (_rule: any, value: string, callback: (e?: Error) => void) => {
  if (!value) {
    callback(new Error('请再次输入新密码'))
  } else if (value !== form.newPassword) {
    callback(new Error('两次输入的新密码不一致'))
  } else {
    callback()
  }
}

const rules: FormRules = {
  oldPassword: [{ required: true, message: '请输入当前密码', trigger: 'blur' }],
  newPassword: [{ required: true, validator: validateNewPassword, trigger: 'blur' }],
  confirmPassword: [{ required: true, validator: validateConfirmPassword, trigger: 'blur' }]
}

async function submit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return
  loading.value = true
  try {
    await updateProfilePassword(form.oldPassword, form.newPassword)
    ElMessage.success('密码已修改，请使用新密码重新登录')
    // 修改密码后服务端已让全部会话失效；清理本地标记后回登录页换取新会话
    userStore.clearAuthState()
    router.replace('/login')
  } catch (error: any) {
    ElMessage.error(error?.msg || error?.message || '修改密码失败，请稍后重试')
  } finally {
    loading.value = false
  }
}

async function logoutAndExit() {
  try {
    await userStore.logOut()
  } catch {
    // 即使服务端退出失败也清理本地提示，避免停在强制改密页
    userStore.clearAuthState()
  }
  router.replace('/login')
}
</script>

<style scoped>
.force-footer {
  margin-top: var(--mo-sp-4, 16px);
  text-align: center;
}
</style>
