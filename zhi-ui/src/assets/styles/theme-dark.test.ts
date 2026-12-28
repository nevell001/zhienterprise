import { describe, expect, it } from 'vitest'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

const stylesheet = readFileSync(resolve(__dirname, 'theme-dark.css'), 'utf-8')

describe('theme-dark stylesheet', () => {
  it('深色主按钮禁用态使用配对深墨前景色，避免白字压在提亮浅底上不可读', () => {
    // Element Plus 的主按钮禁用态默认白字 + primary-light-5 浅底；
    // 深色模式把主色向白提亮后，这个组合对比度极低（如“添加标签”禁用态）。
    expect(stylesheet).toContain('html.dark .el-button--primary.is-disabled,')
    expect(stylesheet).toContain('--el-button-disabled-text-color: var(--mo-on-primary, #06272e);')
  })
})
