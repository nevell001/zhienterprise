import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { siteRoutes } from '@/router/site'
import {
  SITE_EXACT_PATHS,
  SITE_PREFIX_PATTERNS,
  SITE_PUBLIC_PATH_PATTERNS,
  isSitePublicPath
} from './sitePaths'

const toSample = (path: string): string => path.replace(/:\w+/g, '1')
const toPattern = (path: string): string => path.replace(/:\w+/g, '*')

const publicSiteRoutes = siteRoutes.filter(route => route.meta?.preview !== true)
const previewSiteRoutes = siteRoutes.filter(route => route.meta?.preview === true)

// router/site.ts 之外仍属于公开白名单的根级路由（见 router/index.ts）
const ROOT_PUBLIC_PATHS = ['/', '/index', '/login', '/force-password', '/404']

const readSource = (file: string): string => readFileSync(resolve(process.cwd(), file), 'utf-8')

describe('站点公开路径单一来源', () => {
  it('固定路径 + 动态模式与 router/site.ts 公开路由及根级公开路由完全一致', () => {
    const expected = [
      ...publicSiteRoutes.map(route => toPattern(route.path)),
      ...ROOT_PUBLIC_PATHS
    ].sort()

    expect([...SITE_EXACT_PATHS, ...SITE_PREFIX_PATTERNS].sort()).toEqual(expected)
    expect(SITE_PUBLIC_PATH_PATTERNS).toEqual([...SITE_EXACT_PATHS, ...SITE_PREFIX_PATTERNS])
  })

  it('清单内没有重复模式', () => {
    const all = [...SITE_PUBLIC_PATH_PATTERNS]
    expect(new Set(all).size).toBe(all.length)
  })

  it.each(publicSiteRoutes.map(route => route.path))(
    '公开路由 %s 的示例路径可匿名访问',
    routePath => {
      expect(isSitePublicPath(toSample(routePath))).toBe(true)
    }
  )

  it.each(previewSiteRoutes.map(route => route.path))(
    '预览路由 %s 不进入公开路径（仍需登录）',
    routePath => {
      expect(isSitePublicPath(toSample(routePath))).toBe(false)
    }
  )

  it.each(SITE_EXACT_PATHS)('固定路径 %s 精确放行', path => {
    expect(isSitePublicPath(path)).toBe(true)
  })

  it.each(SITE_PREFIX_PATTERNS)('动态模式 %s 只匹配单段示例', pattern => {
    expect(isSitePublicPath(pattern.replace('*', '1'))).toBe(true)
  })

  it('动态模式只匹配一层，且友链仅放行申请页', () => {
    expect(isSitePublicPath('/article')).toBe(false)
    expect(isSitePublicPath('/article/1/extra')).toBe(false)
    expect(isSitePublicPath('/friend-links/apply')).toBe(true)
    expect(isSitePublicPath('/friend-links/other')).toBe(false)
  })
})

describe('消费者共用单一来源', () => {
  const importPattern = /import\s*\{\s*isSitePublicPath\s*\}\s*from\s*'@\/config\/sitePaths'/

  it('permission.ts 从共享配置导入白名单判定，不再手写数组', () => {
    const source = readSource('src/permission.ts')

    expect(source).toMatch(importPattern)
    expect(source).not.toMatch(/\bconst\s+whiteList\s*=/)
  })

  it('request.ts 从共享配置派生 isFrontSitePath，不再手写路径数组', () => {
    const source = readSource('src/utils/request.ts')

    expect(source).toMatch(importPattern)
    expect(source).not.toContain('FRONT_EXACT_PATHS')
    expect(source).not.toContain('FRONT_PREFIX_PATHS')
  })
})
