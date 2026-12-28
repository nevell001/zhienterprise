/**
 * 公开站点设置的加载器。
 *
 * 站点设置加载失败时不能静默退回默认值：默认值与后台配置可能不一致（例如搜索/页脚
 * 开关），所以这里做有限次重试并输出告警；只有成功且非空的响应才会覆盖已有设置，
 * 失败响应不会清掉此前成功加载的配置。
 */
export interface SiteSettingsLoaderOptions {
  /** 拉取公开设置，期望返回 { data: 设置对象 } */
  fetchSettings: () => Promise<{ data?: unknown } | null | undefined>
  /** 将成功加载的设置写入 store */
  applySettings: (settings: Record<string, unknown>) => void
  /** 是否仍在 60 秒复用窗口内 */
  isFresh: () => boolean
  /** 重试间隔，默认 5 秒 */
  retryDelayMs?: number
  /** 最多重试次数，默认 2 次 */
  maxRetries?: number
  /** 告警输出，默认 console.warn */
  warn?: (message: string, error?: unknown) => void
}

export interface SiteSettingsLoader {
  load: (force?: boolean) => Promise<void>
  dispose: () => void
}

export function createSiteSettingsLoader(options: SiteSettingsLoaderOptions): SiteSettingsLoader {
  const retryDelayMs = options.retryDelayMs ?? 5000
  const maxRetries = options.maxRetries ?? 2
  const warn = options.warn ?? ((message: string, error?: unknown) => console.warn(message, error))

  let retryTimer: ReturnType<typeof setTimeout> | null = null
  let retries = 0
  let disposed = false

  async function load(force = false): Promise<void> {
    if (disposed || (!force && options.isFresh())) return
    try {
      const response = await options.fetchSettings()
      const settings = response?.data
      if (
        settings &&
        typeof settings === 'object' &&
        !Array.isArray(settings) &&
        Object.keys(settings).length > 0
      ) {
        options.applySettings(settings as Record<string, unknown>)
        retries = 0
        return
      }
      scheduleRetry(new Error('站点设置响应为空'))
    } catch (error) {
      scheduleRetry(error)
    }
  }

  function scheduleRetry(error: unknown): void {
    if (disposed) return
    if (retries >= maxRetries) {
      warn(`站点设置加载失败，已重试 ${maxRetries} 次，继续使用现有/默认配置`, error)
      return
    }
    retries += 1
    warn(`站点设置加载失败，将使用现有/默认值，${retryDelayMs}ms 后第 ${retries} 次重试`, error)
    retryTimer = setTimeout(() => {
      retryTimer = null
      void load(true)
    }, retryDelayMs)
  }

  function dispose(): void {
    disposed = true
    if (retryTimer) {
      clearTimeout(retryTimer)
      retryTimer = null
    }
  }

  return { load, dispose }
}
