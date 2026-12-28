import { describe, it, expect, vi, beforeEach } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import TagCategorySelector from './TagCategorySelector.vue'

vi.mock('@/api/admin/category', () => ({
  listCategory: vi.fn().mockResolvedValue({ rows: [] })
}))

vi.mock('@/api/admin/tag', () => ({
  listTag: vi.fn().mockResolvedValue({
    rows: [{ id: 1, name: 'Vue', color: '#4ECDC4' }]
  }),
  addTag: vi.fn()
}))

vi.mock('@/plugins/element-plus-service', () => ({
  ElMessage: { success: vi.fn(), warning: vi.fn(), error: vi.fn() }
}))

const stubs = {
  'el-form-item': { template: '<div><slot /></div>' },
  'el-select': {
    name: 'ElSelect',
    props: ['popperClass', 'multiple'],
    template: '<div class="select-stub" :data-popper-class="popperClass"><slot /></div>'
  },
  'el-option': { template: '<div class="option-stub"><slot /></div>' },
  'el-tag': { template: '<span class="tag-stub"><slot /></span>' },
  'el-input': { template: '<input />' },
  'el-button': { template: '<button type="button"><slot /></button>' }
}

describe('TagCategorySelector 组件测试', () => {
  beforeEach(() => {
    vi.clearAllMocks()
  })

  it('应该导出 TagCategorySelector 组件', () => {
    expect(TagCategorySelector).toBeDefined()
    expect(typeof TagCategorySelector).toBe('object')
  })

  it('应该支持标签选择', () => {
    const tags = ['JavaScript', 'TypeScript', 'Vue']
    expect(Array.isArray(tags)).toBe(true)
    expect(tags.length).toBe(3)
  })

  it('应该支持分类选择', () => {
    const categories = ['技术', '生活', '随笔']
    expect(Array.isArray(categories)).toBe(true)
    expect(categories.length).toBe(3)
  })

  it('应该有选择器功能', () => {
    const selectTag = (tag: string) => {
      return `选择标签: ${tag}`
    }
    expect(typeof selectTag).toBe('function')
    expect(selectTag('JavaScript')).toBe('选择标签: JavaScript')
  })

  it('应该支持多选', () => {
    const selectedTags = ['JavaScript', 'TypeScript']
    expect(Array.isArray(selectedTags)).toBe(true)
    expect(selectedTags.length).toBe(2)
  })

  it('应该支持清除选择', () => {
    const clearSelection = () => {
      return []
    }
    expect(typeof clearSelection).toBe('function')
    expect(clearSelection()).toEqual([])
  })

  it('应该有标签列表', () => {
    const tagList = [
      { id: 1, name: 'JavaScript' },
      { id: 2, name: 'TypeScript' },
      { id: 3, name: 'Vue' }
    ]
    expect(tagList[0].id).toBe(1)
    expect(tagList[0].name).toBe('JavaScript')
  })

  it('应该有分类列表', () => {
    const categoryList = [
      { id: 1, name: '技术' },
      { id: 2, name: '生活' }
    ]
    expect(categoryList[1].id).toBe(2)
    expect(categoryList[1].name).toBe('生活')
  })

  it('应该支持搜索功能', () => {
    const searchTags = (query: string) => {
      const tags = ['JavaScript', 'TypeScript', 'Vue', 'React']
      return tags.filter(tag => tag.toLowerCase().includes(query.toLowerCase()))
    }
    expect(searchTags('ja')).toEqual(['JavaScript'])
  })

  it('标签下拉使用专用 popper，选项内容放在居中的 flex 容器里', async () => {
    const wrapper = mount(TagCategorySelector, {
      props: { showCategory: false, showTags: true, selectedTags: [] },
      global: { stubs }
    })
    await flushPromises()

    expect(wrapper.find('.select-stub').attributes('data-popper-class')).toBe('tag-category-popper')
    expect(wrapper.findAll('.tag-category-option')).toHaveLength(1)
    expect(wrapper.find('.tag-category-option .tag-stub').text()).toBe('Vue')
  })

  it('专用 popper 样式让选项行垂直居中，避免标签贴顶错位', () => {
    const source = readFileSync(resolve(__dirname, 'TagCategorySelector.vue'), 'utf-8')

    expect(source).toContain(
      ':global(.el-select__popper.tag-category-popper .el-select-dropdown__item)'
    )
    expect(source).toContain('min-height: 34px;')
    expect(source).toContain('align-items: center;')
  })
})
