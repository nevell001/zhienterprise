import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import ArticlePreviewBanner from './ArticlePreviewBanner.vue'

const RouterLinkStub = {
  props: ['to'],
  template:
    '<a class="stub-link" :data-path="to.path || to" :data-id="to.query && to.query.id"><slot /></a>'
}

function mountBanner(props: Record<string, unknown> = {}) {
  return mount(ArticlePreviewBanner, {
    props: { status: 2, publishTime: '2030-01-02 03:04:05', adminPath: '/admin/article', ...props },
    global: { stubs: { RouterLink: RouterLinkStub } }
  })
}

describe('ArticlePreviewBanner', () => {
  it('提供编辑深链时同时显示返回编辑与返回管理列表', () => {
    const wrapper = mountBanner({
      editorPath: { path: '/admin/article', query: { id: '42' } }
    })

    expect(wrapper.find('.preview-edit').text()).toBe('返回编辑')
    expect(wrapper.find('.preview-edit').attributes('data-path')).toBe('/admin/article')
    expect(wrapper.find('.preview-edit').attributes('data-id')).toBe('42')
    expect(wrapper.find('.preview-back').text()).toBe('返回编辑')
    expect(wrapper.findAll('.preview-back').map(node => node.text())).toContain('返回管理列表')
    expect(wrapper.text()).toContain('计划发布：2030-01-02 03:04')
  })

  it('没有编辑深链时只保留返回管理列表', () => {
    const wrapper = mountBanner()

    expect(wrapper.find('.preview-edit').exists()).toBe(false)
    expect(wrapper.findAll('.preview-back')).toHaveLength(1)
    expect(wrapper.find('.preview-back').text()).toBe('返回管理列表')
    expect(wrapper.find('.preview-back').attributes('data-path')).toBe('/admin/article')
  })
})
