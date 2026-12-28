import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { createSiteSettingsLoader } from './siteSettingsLoader'

describe('createSiteSettingsLoader', () => {
  beforeEach(() => {
    vi.useFakeTimers()
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('60 秒内已刷新过则不重复请求', async () => {
    const fetchSettings = vi.fn().mockResolvedValue({ data: { search_enabled: true } })
    const loader = createSiteSettingsLoader({
      fetchSettings,
      applySettings: vi.fn(),
      isFresh: () => true
    })
    await loader.load()
    expect(fetchSettings).not.toHaveBeenCalled()
    loader.dispose()
  })

  it('成功加载时写入设置且不告警', async () => {
    const applySettings = vi.fn()
    const warn = vi.fn()
    const loader = createSiteSettingsLoader({
      fetchSettings: vi.fn().mockResolvedValue({ data: { search_enabled: false } }),
      applySettings,
      isFresh: () => false,
      warn
    })
    await loader.load()
    expect(applySettings).toHaveBeenCalledWith({ search_enabled: false })
    expect(warn).not.toHaveBeenCalled()
    loader.dispose()
  })

  it('加载失败时会告警并重试，重试成功后写入设置', async () => {
    const applySettings = vi.fn()
    const warn = vi.fn()
    const fetchSettings = vi
      .fn()
      .mockRejectedValueOnce(new Error('network'))
      .mockResolvedValueOnce({ data: { blog_name: '重试成功' } })
    const loader = createSiteSettingsLoader({
      fetchSettings,
      applySettings,
      isFresh: () => false,
      retryDelayMs: 5000,
      warn
    })

    await loader.load()
    expect(fetchSettings).toHaveBeenCalledTimes(1)
    expect(warn).toHaveBeenCalledWith(
      expect.stringContaining('5000ms 后第 1 次重试'),
      expect.any(Error)
    )

    await vi.advanceTimersByTimeAsync(5000)
    expect(fetchSettings).toHaveBeenCalledTimes(2)
    expect(applySettings).toHaveBeenCalledWith({ blog_name: '重试成功' })
    loader.dispose()
  })

  it('空响应也视为失败，不会用空对象覆盖默认配置', async () => {
    const applySettings = vi.fn()
    const warn = vi.fn()
    const loader = createSiteSettingsLoader({
      fetchSettings: vi.fn().mockResolvedValue({ data: {} }),
      applySettings,
      isFresh: () => false,
      maxRetries: 1,
      retryDelayMs: 5000,
      warn
    })
    await loader.load()
    expect(applySettings).not.toHaveBeenCalled()
    await vi.advanceTimersByTimeAsync(5000)
    expect(warn).toHaveBeenLastCalledWith(expect.stringContaining('已重试 1 次'), expect.any(Error))
    loader.dispose()
  })

  it('超过最大重试次数后停止，并保留已有设置', async () => {
    const applySettings = vi.fn()
    const warn = vi.fn()
    const fetchSettings = vi.fn().mockRejectedValue(new Error('network'))
    const loader = createSiteSettingsLoader({
      fetchSettings,
      applySettings,
      isFresh: () => false,
      maxRetries: 2,
      retryDelayMs: 1000,
      warn
    })
    await loader.load()
    await vi.advanceTimersByTimeAsync(1000)
    await vi.advanceTimersByTimeAsync(1000)
    await vi.advanceTimersByTimeAsync(1000)
    expect(fetchSettings).toHaveBeenCalledTimes(3)
    expect(warn).toHaveBeenLastCalledWith(expect.stringContaining('已重试 2 次'), expect.any(Error))
    expect(applySettings).not.toHaveBeenCalled()
    loader.dispose()
  })

  it('销毁后取消待执行的重试', async () => {
    const fetchSettings = vi.fn().mockRejectedValue(new Error('network'))
    const loader = createSiteSettingsLoader({
      fetchSettings,
      applySettings: vi.fn(),
      isFresh: () => false,
      retryDelayMs: 1000,
      warn: vi.fn()
    })
    await loader.load()
    loader.dispose()
    await vi.advanceTimersByTimeAsync(5000)
    expect(fetchSettings).toHaveBeenCalledTimes(1)
  })
})
