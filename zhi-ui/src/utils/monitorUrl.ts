/**
 * Actuator 监控入口地址解析（Prometheus / Grafana 监控栈已从项目移除，只保留 Spring Boot Actuator）。
 *
 * 优先级（高 → 低）：
 *   1. 后台「站点设置 → 站点信息 → Actuator 入口」里配置的地址（留空表示自动推导）
 *   2. 构建期环境变量 `VITE_ACTUATOR_URL`
 *   3. 默认同源相对路径 `/manage/actuator`（dev 由 Vite 代理、prod 由 Nginx 代理）
 *
 * 说明：生产镜像里的前端是构建产物，容器 `environment` 传入的变量对 SPA 无效，
 * 所以「换域名不用重新构建」这件事必须靠后台设置或同源默认路径来保证。
 */

export const ACTUATOR_DEFAULT_PATH = '/manage/actuator'

export interface ActuatorUrlOptions {
  /** 后台设置值（空串 / null 表示未配置） */
  configured?: string | null
  /** 构建期环境变量兜底 */
  envUrl?: string | null
}

/** 去掉首尾空白与结尾斜杠；缺协议的地址补成协议相对写法（//host:port） */
export function normalizeMonitorUrl(value?: string | null): string {
  const trimmed = String(value ?? '').trim()
  if (!trimmed) return ''
  const withoutSlash = trimmed.replace(/\/+$/, '')
  if (withoutSlash.startsWith('/')) return withoutSlash
  if (/^[a-z][a-z0-9+.-]*:\/\//i.test(withoutSlash)) return withoutSlash
  return `//${withoutSlash}`
}

/** 解析 Actuator 入口地址：后台设置 → 构建期环境变量 → 同源默认路径 */
export function resolveActuatorUrl(options: ActuatorUrlOptions = {}): string {
  const configured = normalizeMonitorUrl(options.configured)
  if (configured) return configured
  return normalizeMonitorUrl(options.envUrl) || ACTUATOR_DEFAULT_PATH
}

/** 从 Actuator 端点 href 里取出相对入口地址的路径（如 /health） */
function endpointPath(href: string): string {
  const raw = String(href ?? '').trim()
  if (!raw) return ''
  let pathname = raw
  try {
    pathname = new URL(raw).pathname
  } catch {
    // 已是相对路径，直接用
  }
  const index = pathname.indexOf(ACTUATOR_DEFAULT_PATH)
  if (index >= 0) return pathname.slice(index + ACTUATOR_DEFAULT_PATH.length)
  return pathname.startsWith('/') ? pathname : `/${pathname}`
}

/**
 * 把后端返回的 Actuator 端点 href（通常是容器内地址，如 http://zhi-admin:8080/manage/actuator/health）
 * 转换为当前可访问的地址：只保留端点路径，再接到解析出的入口地址上。
 */
export function resolveActuatorEndpointUrl(base: string, href: string): string {
  const normalizedBase = normalizeMonitorUrl(base) || ACTUATOR_DEFAULT_PATH
  const absoluteBase = /^(https?:)?\/\//i.test(normalizedBase)
    ? normalizedBase
    : typeof window !== 'undefined'
      ? `${window.location.origin}${normalizedBase}`
      : normalizedBase
  const path = endpointPath(href)
  return path ? `${absoluteBase.replace(/\/+$/, '')}${path}` : absoluteBase
}
