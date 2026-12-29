import axios, {
  AxiosInstance,
  AxiosRequestConfig,
  AxiosResponse,
  InternalAxiosRequestConfig
} from 'axios'
import { ElNotification, ElMessageBox, ElMessage, ElLoading } from '@/plugins/element-plus-service'
import { clearAuthHint } from '@/utils/auth'
import errorCode from '@/utils/errorCode'
import { tansParams, blobValidate } from '@/utils/zhi'
import cache from '@/plugins/cache'
import { saveAs } from 'file-saver'
import { useUserStore } from '@/stores/user'
import { logger } from '@/utils/logger'
import { isSitePublicPath } from '@/config/sitePaths'

interface DownloadConfig extends AxiosRequestConfig {
  [key: string]: any
}

let downloadLoadingInstance: any
// 是否显示重新登录
export const isRelogin = { show: false }

axios.defaults.headers['Content-Type'] = 'application/json;charset=utf-8'
// 创建axios实例
const baseApi = import.meta.env?.VITE_APP_BASE_API || '/dev-api'
const service: AxiosInstance = axios.create({
  // axios中请求配置有baseURL选项，表示请求URL公共部分
  baseURL: baseApi,
  // 超时
  timeout: 10000
})

// request拦截器
service.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    if (config.url && config.url.startsWith('/api/')) {
      config.baseURL = ''
    }

    // 如果是 FormData，删除 Content-Type 让浏览器自动设置为 multipart/form-data
    if (isFormDataRequest(config)) {
      delete (config.headers as any)['Content-Type']
    }

    // 是否需要防止数据重复提交
    const isRepeatSubmit = (config.headers as any)?.repeatSubmit === false
    // JWT 存在 HttpOnly Cookie 中，由浏览器自动随同源请求携带；JS 不再读取/拼接 Authorization 头
    // get请求映射params参数
    if (config.method === 'get' && config.params) {
      let url = config.url + '?' + tansParams(config.params)
      url = url.slice(0, -1)
      config.params = {}
      config.url = url
    }
    if (!isRepeatSubmit && (config.method === 'post' || config.method === 'put')) {
      // 对于 FormData 请求，跳过重复提交检查（FormData 包含文件数据，不适合序列化）
      if (isFormDataRequest(config)) {
        return config
      }

      // 对于包含HTML内容的请求，完全跳过重复提交检查的所有相关操作
      const isHtmlContent =
        config.data &&
        typeof config.data === 'object' &&
        (config.data as any).content &&
        (config.data as any).content.includes('<')

      if (isHtmlContent) {
        // 对于HTML内容，直接跳过整个重复提交检查逻辑
        return config
      }

      // 对于非HTML内容，进行完整的重复提交检查
      const requestObj = {
        url: config.url,
        data: typeof config.data === 'object' ? JSON.stringify(config.data) : config.data,
        time: new Date().getTime()
      }

      const requestSize = JSON.stringify(requestObj).length // 请求数据大小
      const limitSize = 5 * 1024 * 1024 // 限制存放数据5M
      if (requestSize >= limitSize) {
        logger.warn(`[${config.url}]: ` + '请求数据大小超出允许的5M限制，无法进行防重复提交验证。')
        return config
      }

      const sessionObj = cache.session.getJSON('sessionObj')
      if (sessionObj === undefined || sessionObj === null || sessionObj === '') {
        cache.session.setJSON('sessionObj', requestObj)
      } else {
        const s_url = sessionObj.url // 请求地址
        const s_data = sessionObj.data // 请求数据
        const s_time = sessionObj.time // 请求时间
        const interval = 1000 // 间隔时间(ms)，小于此时间视为重复提交
        if (
          s_data === requestObj.data &&
          requestObj.time - s_time < interval &&
          s_url === requestObj.url
        ) {
          const message = '数据正在处理，请勿重复提交'
          logger.warn(`[${s_url}]: ` + message)
          return Promise.reject(new Error(message))
        } else {
          cache.session.setJSON('sessionObj', requestObj)
        }
      }
    }
    return config
  },
  error => {
    return Promise.reject(error)
  }
)

// 站点前台页面路径统一来自 config/sitePaths（与 router/site.ts、permission.ts 白名单同源）：
// 这些页面允许匿名访问，401 时降级为空数据而非跳转登录页
/** 判断当前浏览器地址是否为站点前台页面 */
export const isFrontSitePath = (path: string): boolean => isSitePublicPath(path)

/**
 * 401 统一处理：HTTP 200 + body.code=401（旧）与真实 HTTP 401（新）共用。
 * 站点公开路径的匿名读取降级为空结果，写请求仍拒绝；后台页面清状态跳登录。
 */
function handleUnauthorizedResponse(res: any) {
  // 会话已失效：前端只清非敏感登录提示与旧版可读 Cookie，HttpOnly JWT 由服务端过期/退出清理
  clearAuthHint()
  // 检查当前访问的路径是否为站点前台页面
  const currentPath = window.location.pathname
  const isFrontPath = isFrontSitePath(currentPath)

  // 站点前台的匿名读取：401 是正常的“未登录”，降级为空结果而非跳转登录页
  if (isFrontPath) {
    const method = String(res.config?.method || 'get').toLowerCase()
    const isReadOnly = method === 'get' || method === 'head' || method === 'options'
    if (isReadOnly) {
      logger.warn('匿名用户访问站点页面，返回空数据或默认数据')
      // 对于站点前台页面，返回空数据而不是强制登录
      return Promise.resolve({ code: 200, data: null, msg: '匿名访问' })
    }
    // 写请求不能伪装成功：留言/咨询/评论等提交遇到 401 时若 resolve，页面会误报“提交成功”
    logger.warn('前台写请求鉴权失败，按失败返回', { url: res.config?.url, method })
    return Promise.reject(new Error(res.data?.msg || '登录状态已失效，请刷新页面后重试'))
  }

  // 对于后台管理页面，清除用户状态并重定向到登录页
  logger.warn('登录状态已过期，清除用户状态并重定向到登录页')
  const userStore = useUserStore()
  userStore.token = ''
  userStore.roles = []
  userStore.permissions = []
  // 使用 window.location.replace 避免重复历史记录
  window.location.replace('/login')
  return Promise.reject('无效的会话，或者会话已过期，请重新登录。')
}

// 响应拦截器
service.interceptors.response.use(
  (res: AxiosResponse) => {
    // 未设置状态码则默认成功状态
    const code = res.data.code || 200
    // 获取错误信息
    const msg = errorCode[code] || res.data.msg || errorCode['default']
    // 二进制数据则直接返回
    if (res.request.responseType === 'blob' || res.request.responseType === 'arraybuffer') {
      return res.data
    }
    if (code === 401) {
      return handleUnauthorizedResponse(res)
    } else if (code === 428) {
      // 强制改密：后端对仍使用默认口令的会话统一返回 428（含 /statistics 等后台命名空间）。
      // 必须在这里收口跳改密页 —— 否则按 default 提示「系统未知错误」，用户根本不知道要改密码。
      clearAuthHint()
      if (window.location.pathname !== '/force-password') {
        logger.warn('账号仍在使用默认密码，跳转强制改密')
        window.location.replace('/force-password')
      }
      return Promise.reject(new Error(res.data?.msg || msg))
    } else if (code === 500) {
      logger.error('服务器错误:', {
        url: res.config.url,
        method: res.config.method,
        status: res.status,
        response: res.data
      })
      // silent：调用方自行降级处理（如可选 slug 页面不存在属正常态），不弹兜底 toast
      if (!(res.config as any)?.silent) {
        ElMessage({
          message: `服务器错误: ${msg}`,
          type: 'error',
          duration: 5000
        })
      }
      return Promise.reject(new Error(msg))
    } else if (code === 601) {
      ElMessage({ message: msg, type: 'warning' })
      return Promise.reject(new Error(msg))
    } else if (code !== 200) {
      if (!(res.config as any)?.silent) {
        ElNotification.error({ title: msg })
      }
      return Promise.reject('error')
    } else {
      return Promise.resolve(res.data)
    }
  },
  error => {
    // 未认证现在返回真实 HTTP 401；复用与 HTTP 200+body.code=401 完全相同的降级/跳转逻辑
    if (error?.response?.data?.code === 401) {
      return handleUnauthorizedResponse({
        data: error.response.data,
        config: error.config,
        request: error.request,
        status: error.response.status
      })
    }
    // 后端部分错误已返回真实 HTTP 状态（如 403 权限不足、413 上传超限），
    // 此时 Axios 走 error 分支；优先展示服务端 body.msg，避免只显示「系统接口 413 异常」。
    const serverMsg =
      error?.response?.data && typeof error.response.data === 'object'
        ? error.response.data.msg
        : undefined
    if (typeof serverMsg === 'string' && serverMsg.trim()) {
      if (!(error.config as any)?.silent) {
        ElMessage({ message: serverMsg, type: 'error', duration: 5 * 1000 })
      }
      return Promise.reject(error)
    }
    let { message } = error
    if (message == 'Network Error') {
      message = '后端接口连接异常'
    } else if (message.includes('timeout')) {
      message = '系统接口请求超时'
    } else if (message.includes('Request failed with status code')) {
      message = '系统接口' + message.substr(message.length - 3) + '异常'
    }
    ElMessage({ message: message, type: 'error', duration: 5 * 1000 })
    return Promise.reject(error)
  }
)

// 通用下载方法
export function download(
  url: string,
  params: any,
  filename: string,
  config?: DownloadConfig
): void {
  downloadLoadingInstance = ElLoading.service({
    text: '正在下载数据，请稍候',
    background: 'rgba(0, 0, 0, 0.7)'
  })
  service
    .post(url, params, {
      transformRequest: [
        params => {
          return tansParams(params)
        }
      ],
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      responseType: 'blob',
      ...config
    } as AxiosRequestConfig)
    .then(async (data: any) => {
      const isBlob = blobValidate(data)
      if (isBlob) {
        const blob = new Blob([data])
        saveAs(blob, filename)
      } else {
        const resText = await (data as Blob).text()
        const rspObj = JSON.parse(resText)
        const errMsg = errorCode[rspObj.code] || rspObj.msg || errorCode['default']
        ElMessage.error(errMsg)
      }
      downloadLoadingInstance.close()
    })
    .catch(r => {
      logger.error(r)
      ElMessage.error('下载文件出现错误，请联系管理员！')
      downloadLoadingInstance.close()
    })
}

/**
 * 是否 FormData 请求（上传文件）：这类请求不能序列化，因此跳过请求体序列化与重复提交检查。
 * 抽成纯函数以便直接断言行为，而不是在测试里复述判定条件。
 */
export function isFormDataRequest(config: { data?: unknown } | null | undefined): boolean {
  if (!config || typeof FormData === 'undefined') return false
  return config.data instanceof FormData
}

export default service
