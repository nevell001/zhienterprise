import { describe, it, expect, vi, beforeEach, afterEach } from 'vitest'
import { setActivePinia, createPinia } from 'pinia'

// Mock auth - 使用 hoisted 确保在导入 store 之前执行
vi.mock('@/utils/auth', () => ({
  getAuthHint: vi.fn(() => true),
  clearAuthHint: vi.fn()
}))

// Mock unifiedAuth API - 使用 hoisted 确保在导入 store 之前执行
vi.mock('@/api/unifiedAuth', () => ({
  unifiedLogin: vi.fn(),
  getUserInfo: vi.fn()
}))

// Mock API - 使用 hoisted 确保在导入 store 之前执行
vi.mock('@/api/login', () => ({
  logout: vi.fn()
}))

// Import the store after mocking
import { useUserStore } from '@/stores/user'

// Import mock functions
import { getAuthHint as mockGetAuthHint, clearAuthHint as mockClearAuthHint } from '@/utils/auth'
import { logout as mockLogout } from '@/api/login'
import { getUserInfo as mockGetUserInfo, unifiedLogin as mockUnifiedLogin } from '@/api/unifiedAuth'

describe('User Store 测试', () => {
  let userStore: any

  beforeEach(() => {
    // 重置 pinia
    setActivePinia(createPinia())
    // 重置 mock
    mockGetAuthHint.mockReturnValue(true)
    vi.clearAllMocks()
    // 创建新的 store 实例
    userStore = useUserStore()
  })

  afterEach(() => {
    vi.restoreAllMocks()
  })

  describe('state 初始化', () => {
    it('应该正确初始化状态', () => {
      expect(userStore.token).toBeDefined()
      expect(userStore.name).toBe('')
      expect(userStore.avatar).toBe('')
      expect(userStore.roles).toEqual([])
      expect(userStore.permissions).toEqual([])
    })

    it('应该从登录提示 Cookie 判断初始登录态', () => {
      mockGetAuthHint.mockReturnValue(true)
      setActivePinia(createPinia())
      expect(useUserStore().token).toBe('cookie-session')

      mockGetAuthHint.mockReturnValue(false)
      setActivePinia(createPinia())
      expect(useUserStore().token).toBe('')
    })
  })

  describe('login action', () => {
    it('应该把登录响应的 mustChangePassword 写入状态', async () => {
      mockUnifiedLogin.mockResolvedValue({ code: 200, data: { mustChangePassword: true } })

      await userStore.login({ username: 'admin', password: 'admin123' })

      expect(userStore.mustChangePassword).toBe(true)
    })

    it('应该成功登录并设置 token', async () => {
      const userInfo = {
        username: 'admin',
        password: 'test-password',
        code: '1234',
        uuid: 'uuid-123'
      }
      const mockResponse = { code: 200, data: {} }
      mockUnifiedLogin.mockResolvedValue(mockResponse)

      await expect(userStore.login(userInfo)).resolves.toBeUndefined()

      expect(mockUnifiedLogin).toHaveBeenCalledWith({
        username: 'admin',
        password: 'test-password',
        code: '1234',
        uuid: 'uuid-123',
        rememberMe: undefined
      })
      // 不再把 JWT 写入 JS；登录态由 HttpOnly Cookie + 非敏感标记表示
      expect(userStore.token).toBe('cookie-session')
    })

    it('应该处理登录失败', async () => {
      const userInfo = {
        username: 'admin',
        password: 'wrong-password',
        code: '1234',
        uuid: 'uuid-123'
      }
      const error = new Error('登录失败')
      mockUnifiedLogin.mockRejectedValue(error)

      await expect(userStore.login(userInfo)).rejects.toThrow('登录失败')
      expect(mockUnifiedLogin).toHaveBeenCalledWith({
        username: 'admin',
        password: 'wrong-password',
        code: '1234',
        uuid: 'uuid-123',
        rememberMe: undefined
      })
    })

    it('应该去除用户名首尾空格', async () => {
      const userInfo = {
        username: '  admin  ',
        password: 'test-password',
        code: '1234',
        uuid: 'uuid-123'
      }
      mockUnifiedLogin.mockResolvedValue({ data: { token: 'token' } })

      await userStore.login(userInfo)

      expect(mockUnifiedLogin).toHaveBeenCalledWith({
        username: 'admin',
        password: 'test-password',
        code: '1234',
        uuid: 'uuid-123',
        rememberMe: undefined
      })
    })
  })

  describe('getInfo action', () => {
    it('应该成功获取用户信息', async () => {
      const mockResponse = {
        user: {
          userName: 'admin',
          avatar: '/avatar.jpg'
        },
        roles: ['admin'],
        permissions: ['*:*:*']
      }
      mockGetUserInfo.mockResolvedValue(mockResponse)

      const result = await userStore.getInfo()

      expect(mockGetUserInfo).toHaveBeenCalled()
      expect(userStore.name).toBe('admin')
      expect(userStore.roles).toEqual(['admin'])
      expect(userStore.permissions).toEqual(['*:*:*'])
      expect(result).toEqual(mockResponse)
    })

    it('应该处理空头像', async () => {
      const mockResponse = {
        user: {
          userName: 'admin',
          avatar: ''
        },
        roles: ['admin'],
        permissions: ['*:*:*']
      }
      mockGetUserInfo.mockResolvedValue(mockResponse)

      await userStore.getInfo()

      expect(userStore.avatar).toContain('profile.jpg')
    })

    it('应该处理 null 头像', async () => {
      const mockResponse = {
        user: {
          userName: 'admin',
          avatar: null
        },
        roles: ['admin'],
        permissions: ['*:*:*']
      }
      mockGetUserInfo.mockResolvedValue(mockResponse)

      await userStore.getInfo()

      expect(userStore.avatar).toContain('profile.jpg')
    })

    it('应该使用默认角色当 roles 为空', async () => {
      const mockResponse = {
        user: {
          userName: 'admin',
          avatar: '/avatar.jpg'
        },
        roles: [],
        permissions: []
      }
      mockGetUserInfo.mockResolvedValue(mockResponse)

      await userStore.getInfo()

      expect(userStore.roles).toEqual(['ROLE_DEFAULT'])
    })

    it('应该处理获取信息失败', async () => {
      const error = new Error('获取用户信息失败')
      mockGetUserInfo.mockRejectedValue(error)

      await expect(userStore.getInfo()).rejects.toThrow('获取用户信息失败')
    })
  })

  describe('logOut action', () => {
    it('应该成功登出并清除状态', async () => {
      userStore.token = 'test-token'
      userStore.roles = ['admin']
      userStore.permissions = ['*:*:*']
      mockLogout.mockResolvedValue({})

      await expect(userStore.logOut()).resolves.toBeUndefined()

      expect(mockLogout).toHaveBeenCalled()
      expect(userStore.token).toBe('')
      expect(userStore.roles).toEqual([])
      expect(userStore.permissions).toEqual([])
      expect(mockClearAuthHint).toHaveBeenCalled()
    })

    it('应该处理登出失败', async () => {
      const error = new Error('登出失败')
      mockLogout.mockRejectedValue(error)

      await expect(userStore.logOut()).rejects.toThrow('登出失败')
    })
  })

  describe('完整场景测试', () => {
    it('应该支持完整的登录流程', async () => {
      // 登录
      const userInfo = {
        username: 'admin',
        password: 'test-password',
        code: '1234',
        uuid: 'uuid-123'
      }
      mockUnifiedLogin.mockResolvedValue({ code: 200, data: {} })
      await userStore.login(userInfo)

      expect(userStore.token).toBe('cookie-session')

      // 获取用户信息
      const mockResponse = {
        user: {
          userName: 'admin',
          avatar: '/avatar.jpg'
        },
        roles: ['admin'],
        permissions: ['*:*:*']
      }
      mockGetUserInfo.mockResolvedValue(mockResponse)
      await userStore.getInfo()

      expect(userStore.name).toBe('admin')
      expect(userStore.roles).toEqual(['admin'])
      expect(userStore.permissions).toEqual(['*:*:*'])

      // 登出
      mockLogout.mockResolvedValue({})
      await userStore.logOut()

      expect(userStore.token).toBe('')
      expect(userStore.roles).toEqual([])
      expect(userStore.permissions).toEqual([])
    })
  })
})
