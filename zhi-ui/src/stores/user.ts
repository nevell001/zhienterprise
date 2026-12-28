import { defineStore } from 'pinia'
import { unifiedLogin, getUserInfo } from '@/api/unifiedAuth'
import { logout } from '@/api/login'
import { getAuthHint, clearAuthHint } from '@/utils/auth'
import defaultAvatar from '@/assets/images/profile.jpg'

interface UserInfo {
  username: string
  password: string
  code?: string
  uuid?: string
  rememberMe?: boolean
}

interface UserState {
  token: string
  userId?: number | string
  name: string
  nickName: string
  avatar: string
  roles: string[]
  permissions: string[]
  userType: string
  mustChangePassword: boolean
}

export const useUserStore = defineStore('user', {
  state: (): UserState => ({
    // 仅作「已登录」标记，不再保存真实 JWT（JWT 在 HttpOnly Cookie 中，JS 不可读）
    token: getAuthHint() ? 'cookie-session' : '',
    userId: undefined,
    name: '',
    nickName: '',
    avatar: '',
    roles: [],
    permissions: [],
    userType: '',
    mustChangePassword: false
  }),

  actions: {
    /**
     * 登录
     */
    async login(userInfo: UserInfo): Promise<void> {
      const username = userInfo.username.trim()
      const { password, code, uuid, rememberMe } = userInfo
      const res = await unifiedLogin({ username, password, code, uuid, rememberMe })
      if (!res) {
        throw new Error('登录失败')
      }
      // 登录成功后服务端通过 Set-Cookie 下发 HttpOnly JWT；响应体里的 token 仅供 API 客户端兼容
      this.token = 'cookie-session'
      this.mustChangePassword = Boolean(res?.data?.mustChangePassword)
    },

    /**
     * 获取用户信息
     */
    async getInfo(): Promise<any> {
      const res = await getUserInfo()
      const data = res?.data || res

      // 匿名访问（401 拦截器返回的占位响应）：直接返回，不修改状态
      if (!data || !data.user) {
        return res
      }

      const user = data.user
      const avatar =
        user.avatar == '' || user.avatar == null
          ? defaultAvatar
          : (import.meta.env?.VITE_APP_BASE_API || '/dev-api') + user.avatar

      if (data.roles && data.roles.length > 0) {
        this.roles = data.roles
        this.permissions = data.permissions
      } else {
        this.roles = ['ROLE_DEFAULT']
      }
      this.userId = user.userId
      this.name = user.userName
      this.nickName = user.nickName || user.userName || ''
      this.avatar = avatar

      // 确保 userType 是字符串格式，优先从 data.userType 读取，其次从 user.userType 读取
      // 如果都没有，默认为 '01'（普通用户）而非 '00'（管理员）
      const rawUserType = data.userType ?? user.userType
      this.userType = rawUserType != null ? String(rawUserType) : '01'
      this.mustChangePassword = Boolean(data.mustChangePassword)

      this.token = 'cookie-session'
      return res
    },

    /**
     * 退出系统
     */
    logOut(): Promise<void> {
      return new Promise((resolve, reject) => {
        logout()
          .then(() => {
            this.clearAuthState()
            resolve()
          })
          .catch(error => {
            reject(error)
          })
      })
    },

    /** 清空本地登录态与登录提示（服务端 HttpOnly Cookie 在改密后已随会话一起失效） */
    clearAuthState(): void {
      this.token = ''
      this.userId = undefined
      this.name = ''
      this.nickName = ''
      this.avatar = ''
      this.roles = []
      this.permissions = []
      this.userType = ''
      this.mustChangePassword = false
      clearAuthHint()
    }
  }
})
