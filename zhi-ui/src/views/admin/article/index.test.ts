import { describe, it, expect, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import ArticleManage from './index.vue'

const sourcePath = resolve(process.cwd(), 'src/views/admin/article/index.vue')

describe('ArticleManage 视图组件测试', () => {
  it('应该导出 ArticleManage 组件', () => {
    expect(ArticleManage).toBeDefined()
    expect(typeof ArticleManage).toBe('object')
  })

  it('文章编辑器顶部工具栏应该绑定真实编辑器命令', () => {
    const source = readFileSync(sourcePath, 'utf-8')

    expect(source).toContain('ref="richEditorRef"')
    expect(source).toContain('@click="runEditorCommand(\'bold\')"')
    expect(source).toContain('@click="runEditorCommand(\'italic\')"')
    expect(source).toContain('@click="runEditorCommand(\'strike\')"')
    expect(source).toContain('@click="setEditorHeader(1)"')
    expect(source).toContain('@click="runEditorCommand(\'blockquote\')"')
    expect(source).toContain('@click="insertEditorLink"')
    expect(source).toContain('@click="insertEditorImage"')
  })

  it('文章编辑器草稿保存和视图切换不应该是静态文案', () => {
    const source = readFileSync(sourcePath, 'utf-8')

    expect(source).toContain('{{ editorSaveStatusText }}')
    expect(source).toContain('@click="submitForm(0)"')
    expect(source).toContain('@click="submitForm(1)"')
    expect(source).toContain("editorViewMode === 'split'")
    expect(source).toContain("setEditorViewMode('edit')")
    expect(source).toContain("setEditorViewMode('preview')")
    expect(source).not.toContain('草稿已保存 · 刚刚')
    expect(source).not.toContain('@click="form.status = 0"')
  })

  it('列表发布/转草稿走专用状态接口，不再提交整包文章字段', () => {
    const source = readFileSync(sourcePath, 'utf-8')

    expect(source).toContain('updateArticleStatus([Number(row.id)], Number(newStatus))')
    expect(source).not.toContain(
      '// 使用updateArticle接口进行状态更新，传递必要的字段以满足后端验证'
    )
  })

  it('固定栏目（核心业务/解决方案）不允许改内容类型，避免发布后从当前列表消失', () => {
    const source = readFileSync(sourcePath, 'utf-8')

    expect(source).toContain('v-if="!fixedArticleType" prop="articleType"')
    expect(source).toContain('v-else class="fixed-type-hint"')
  })

  it('文章发布页应该使用紧凑的编辑工作区和右侧发布面板', () => {
    const source = readFileSync(sourcePath, 'utf-8')

    expect(source).toContain('width="min(1320px, 96vw)"')
    expect(source).toContain('top="4vh"')
    expect(source).toContain('class="editor-workspace"')
    expect(source).toContain('class="editor-main"')
    expect(source).toContain('class="editor-side-panel"')
    expect(source).toContain('class="side-actions"')
    expect(source).not.toContain('class="editor-sidebar"')
  })

  it('支持从预览页返回编辑深链（?id=）自动打开对应文章编辑器', () => {
    const source = readFileSync(sourcePath, 'utf-8')

    expect(source).toContain('await openEditorFromQuery()')
    expect(source).toContain('route.query.id')
    expect(source).toContain('void openEditorFromQuery()')
  })

  it('分类位于侧栏顶部并标记必填，校验失败时自动滚动到错误项', () => {
    const source = readFileSync(sourcePath, 'utf-8')
    const panel = source.slice(source.indexOf('<aside class="editor-side-panel">'))
    const categoryIndex = panel.search(/class="side-title">\s*分类/)
    const formatIndex = panel.search(/class="side-title">\s*内容格式/)

    expect(source).toContain('scroll-to-error')
    expect(panel).toContain('class="required-mark"')
    expect(categoryIndex).toBeGreaterThan(-1)
    expect(formatIndex).toBeGreaterThan(-1)
    expect(categoryIndex).toBeLessThan(formatIndex)
  })
})
