import { describe, expect, it } from 'vitest'
import {
  ACTUATOR_DEFAULT_PATH,
  normalizeMonitorUrl,
  resolveActuatorEndpointUrl,
  resolveActuatorUrl
} from './monitorUrl'

describe('Actuator 入口地址解析', () => {
  describe('normalizeMonitorUrl', () => {
    it('应该去掉首尾空白与结尾斜杠', () => {
      expect(normalizeMonitorUrl('  https://ops.example.com/actuator/  ')).toBe(
        'https://ops.example.com/actuator'
      )
    })

    it('站内相对路径应保持原样', () => {
      expect(normalizeMonitorUrl('/manage/actuator/')).toBe('/manage/actuator')
    })

    it('缺协议的地址应补成协议相对写法', () => {
      expect(normalizeMonitorUrl('ops.example.com/actuator')).toBe('//ops.example.com/actuator')
    })

    it('空值返回空串', () => {
      expect(normalizeMonitorUrl('')).toBe('')
      expect(normalizeMonitorUrl(null)).toBe('')
      expect(normalizeMonitorUrl(undefined)).toBe('')
    })
  })

  describe('resolveActuatorUrl', () => {
    it('后台配置优先于环境变量', () => {
      expect(
        resolveActuatorUrl({
          configured: 'https://ops.example.com/actuator',
          envUrl: 'https://env.example.com/actuator'
        })
      ).toBe('https://ops.example.com/actuator')
    })

    it('未配置时使用构建期环境变量', () => {
      expect(
        resolveActuatorUrl({ configured: '   ', envUrl: 'https://env.example.com/actuator' })
      ).toBe('https://env.example.com/actuator')
    })

    it('都未配置时回退同源默认路径', () => {
      expect(resolveActuatorUrl()).toBe(ACTUATOR_DEFAULT_PATH)
      expect(resolveActuatorUrl({ configured: '', envUrl: '' })).toBe(ACTUATOR_DEFAULT_PATH)
    })
  })

  describe('resolveActuatorEndpointUrl', () => {
    it('应该把容器内地址转换成当前域名的相对入口地址', () => {
      expect(
        resolveActuatorEndpointUrl(
          '/manage/actuator',
          'http://zhi-admin:8080/manage/actuator/health'
        )
      ).toBe(`${window.location.origin}/manage/actuator/health`)
    })

    it('配置了对外域名时应该接到该域名上（不再出现 localhost/容器名）', () => {
      expect(
        resolveActuatorEndpointUrl(
          'https://ops.example.com/actuator',
          'http://zhi-admin:8080/manage/actuator/metrics/jvm.memory.used'
        )
      ).toBe('https://ops.example.com/actuator/metrics/jvm.memory.used')
    })

    it('href 已是相对路径时也应该正确处理', () => {
      expect(resolveActuatorEndpointUrl('/manage/actuator', '/manage/actuator/info')).toBe(
        `${window.location.origin}/manage/actuator/info`
      )
    })

    it('href 不含入口前缀时应该原样保留其路径', () => {
      expect(resolveActuatorEndpointUrl('/manage/actuator', '/health')).toBe(
        `${window.location.origin}/manage/actuator/health`
      )
    })

    it('入口地址为空时使用默认同源路径', () => {
      expect(resolveActuatorEndpointUrl('', 'http://zhi-admin:8080/manage/actuator/health')).toBe(
        `${window.location.origin}${ACTUATOR_DEFAULT_PATH}/health`
      )
    })
  })
})
