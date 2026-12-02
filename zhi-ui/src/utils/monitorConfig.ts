import { getConfigByKey } from '@/api/admin/setting'
import { logger } from './logger'
import { resolveActuatorUrl } from './monitorUrl'

/**
 * Actuator 入口配置读取。
 *
 * 后台「站点设置 → 站点信息 → Actuator 入口」保存的是 blog_setting 的 `actuator_url`
 * （留空表示同源 `/manage/actuator`）。这里统一读取并交给 `resolveActuatorUrl` 解析。
 *
 * 读取失败（例如当前账号没有 zhi:setting:query 权限）不会报错打断页面，
 * 只记一条日志并继续走环境变量/同源默认路径。
 */

/** 构建期兜底地址（生产镜像里 SPA 读不到容器运行时变量，换域名请用后台设置或同源默认路径） */
const ENV_URL = import.meta.env?.VITE_ACTUATOR_URL

/** 配置缓存（毫秒），避免一个页面里重复请求 */
const CACHE_TTL = 30_000
let cache: { at: number; value: string } | null = null

async function readSetting(key: string): Promise<string> {
  try {
    const response: any = await getConfigByKey(key)
    const value = response?.data ?? response?.configValue ?? response?.msg
    return typeof value === 'string' ? value : ''
  } catch (error) {
    logger.warn(`读取站点设置 ${key} 失败，将改用环境变量或默认路径:`, error)
    return ''
  }
}

async function readActuatorSetting(): Promise<string> {
  if (cache && Date.now() - cache.at < CACHE_TTL) {
    return cache.value
  }
  const value = await readSetting('actuator_url')
  cache = { at: Date.now(), value }
  return value
}

/** 解析 Actuator 入口的最终地址 */
export async function loadMonitorUrl(): Promise<string> {
  const configured = await readActuatorSetting()
  return resolveActuatorUrl({ configured, envUrl: ENV_URL })
}

/** 清空缓存（后台保存设置后调用，或测试使用） */
export function clearMonitorUrlCache(): void {
  cache = null
}
