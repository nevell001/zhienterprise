import { beforeEach, describe, expect, it, vi } from 'vitest'
import { clearMonitorUrlCache, loadMonitorUrl } from './monitorConfig'

const getConfigByKey = vi.fn()

vi.mock('@/api/admin/setting', () => ({
  getConfigByKey: (key: string) => getConfigByKey(key)
}))

vi.mock('./logger', () => ({
  logger: { warn: vi.fn(), error: vi.fn(), info: vi.fn(), log: vi.fn() }
}))

let configured = ''

describe('Actuator 入口配置读取', () => {
  beforeEach(() => {
    getConfigByKey.mockReset()
    clearMonitorUrlCache()
    configured = ''
    getConfigByKey.mockImplementation(() => Promise.resolve({ code: 200, data: configured }))
  })

  it('应该优先使用后台配置的地址（可指向其它域名或反代路径）', async () => {
    configured = 'https://ops.example.com/actuator'
    await expect(loadMonitorUrl()).resolves.toBe('https://ops.example.com/actuator')
  })

  it('未配置时回退同源 /manage/actuator', async () => {
    await expect(loadMonitorUrl()).resolves.toBe('/manage/actuator')
  })

  it('读取失败时不应抛错，回退默认路径', async () => {
    getConfigByKey.mockRejectedValue(new Error('403 forbidden'))
    await expect(loadMonitorUrl()).resolves.toBe('/manage/actuator')
  })

  it('应缓存设置读取结果，避免同一页面重复请求', async () => {
    await loadMonitorUrl()
    const callsAfterFirst = getConfigByKey.mock.calls.length
    await loadMonitorUrl()
    expect(getConfigByKey.mock.calls.length).toBe(callsAfterFirst)
  })
})
