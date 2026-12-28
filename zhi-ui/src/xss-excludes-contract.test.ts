import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

/**
 * XSS 过滤器「豁免面」契约守卫。
 *
 * 背景：`/system/article` 的 `content` 是管理端富文本编辑器保存的 HTML。服务端
 * EscapeUtil/HTMLFilter 只保留 a/img/b/strong/i/em，会把 p/h2/div 等排版标签剥掉，
 * 因此产品决策是 **所有环境统一豁免文章接口**，HTML 安全由渲染层
 * `sanitizeArticleContent`（DOMPurify 白名单）兜底。生产 profile 不能只覆盖为
 * `/api/**,/index`，否则富文本保存后排版会被破坏。
 *
 * 本测试锁住两条前提：base 与 prod 都豁免 `/system/article`，但不得放宽为
 * `/system/**` 整段豁免；前端所有 v-html 渲染点必须经消毒。
 *
 * 注：这是跨产物文本契约（后端 YAML ↔ 前端 sanitize 使用面），行为验证需要启动应用并
 * 实际提交富文本，故采用源码形态断言 —— 与 nginx/设计契约测试同类。
 */
const adminRes = resolve(__dirname, '../../zhi-admin/src/main/resources')
const prodYml = readFileSync(resolve(adminRes, 'application-prod.yml'), 'utf-8')
const baseYml = readFileSync(resolve(adminRes, 'application.yml'), 'utf-8')

/** 取出某个 yml 里 xss.excludes 的值 */
function xssExcludes(yaml: string): string[] {
  const m = yaml.match(/^xss:\s*$([\s\S]*?)(?=^\S|\Z)/m)
  if (!m) return []
  const line = m[1].match(/^\s*excludes:\s*(.+)$/m)
  if (!line) return []
  return line[1]
    .split(',')
    .map(s => s.trim().replace(/^["']|["']$/g, ''))
    .filter(Boolean)
}

describe('XSS 豁免面契约（各环境统一豁免富文本接口，但不得整段豁免）', () => {
  it.each([
    ['base', baseYml],
    ['prod', prodYml]
  ])('%s 的 xss.excludes 必须包含 /system/article（富文本保存依赖）', (_name, yaml) => {
    const excludes = xssExcludes(yaml)
    expect(excludes.length, '未能解析到 excludes，正则可能已失效').toBeGreaterThan(0)
    expect(
      excludes.includes('/system/article'),
      `应豁免 /system/article（当前: ${excludes.join(',')}）—— 否则服务端过滤会剥掉 ` +
        'p/h2/div 等富文本标签'
    ).toBe(true)
  })

  it.each([
    ['base', baseYml],
    ['prod', prodYml]
  ])('%s 不得出现过宽的 /system/** 豁免', (_name, yaml) => {
    const excludes = xssExcludes(yaml)
    expect(
      excludes.some(e => /^\/system\/\*\*?$/.test(e)),
      `不得整段豁免 /system（当前: ${excludes.join(',')}）`
    ).toBe(false)
  })
})

describe('前端 v-html 消毒契约（Hero 标题）', () => {
  it('HeroSection 的 titleHtml 必须经 sanitizeHtml 后才能进入 v-html', () => {
    const src = readFileSync(resolve(__dirname, 'views/site/sections/HeroSection.vue'), 'utf-8')
    expect(src).toContain("from '@/utils/sanitize'")
    // v-html 只允许绑定消毒产物（titleLines/motifSvg），不得直接绑定 titleHtml
    expect(src).not.toMatch(/v-html="[^"]*titleHtml/)
  })
})
