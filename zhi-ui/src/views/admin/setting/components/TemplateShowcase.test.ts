import { describe, it, expect } from 'vitest'
import { mount } from '@vue/test-utils'
import TemplateShowcase from './TemplateShowcase.vue'
import { SITE_TEMPLATES } from '@/config/siteTemplates'

const stubs = {
  'el-button': {
    props: ['disabled'],
    template: '<button class="tpl-btn" :data-disabled="String(!!disabled)"><slot /></button>'
  },
  'el-tag': { template: '<span class="tpl-tag"><slot /></span>' },
  // modelValue=false 时不渲染内容，断言弹窗开合才有意义
  'el-dialog': {
    props: ['modelValue', 'title'],
    template:
      '<div v-if="modelValue" class="tpl-dialog"><span class="dlg-title">{{ title }}</span><slot /><slot name="footer" /></div>'
  }
}

const mountShowcase = (modelValue = 'consult') =>
  mount(TemplateShowcase, { props: { modelValue }, global: { stubs } })

describe('TemplateShowcase 行业模板大图卡片', () => {
  it('渲染全部模板卡片，含名称与适用行业', () => {
    const wrapper = mountShowcase()
    const cards = wrapper.findAll('.tpl-card')
    expect(cards.length).toBe(SITE_TEMPLATES.length)
    SITE_TEMPLATES.forEach(t => {
      const card = cards.find(c => c.text().includes(t.name))
      expect(card, `缺少模板 ${t.name} 的卡片`).toBeTruthy()
      expect(card!.text()).toContain(t.industry)
    })
  })

  it('当前模板卡片带「当前使用」标记且按钮禁用，其余可切换', () => {
    const wrapper = mountShowcase('mfg')
    const cards = wrapper.findAll('.tpl-card')
    const active = cards.find(c => c.text().includes('当前使用'))
    expect(active, '应有且仅有一张当前使用卡片').toBeTruthy()
    expect(active!.text()).toContain('制造业')
    const useBtn = active!.findAll('button').find(b => b.text().includes('使用此模板'))
    expect(useBtn!.attributes('data-disabled')).toBe('true')

    const other = cards.find(c => c.text().includes('管理咨询'))
    const otherBtn = other!.findAll('button').find(b => b.text().includes('使用此模板'))
    expect(otherBtn!.attributes('data-disabled')).toBe('false')
  })

  it('保存中时所有模板切换按钮都禁用，避免并发提交', () => {
    const wrapper = mount(TemplateShowcase, {
      props: { modelValue: 'consult', disabled: true },
      global: { stubs }
    })
    const useButtons = wrapper.findAll('button').filter(b => b.text().includes('使用此模板'))
    expect(useButtons.length).toBe(SITE_TEMPLATES.length)
    expect(useButtons.every(b => b.attributes('data-disabled') === 'true')).toBe(true)
  })

  it('大图标题仅放行换行与行内强调标签（与前台 Hero 同一消毒口径）', () => {
    const wrapper = mountShowcase()
    const titles = wrapper.findAll('.shot-title')
    expect(titles.length).toBe(SITE_TEMPLATES.length)
    for (const title of titles) {
      const html = title.html()
      expect(html).not.toContain('<script')
      // 模板 titleHtml 本身带 <em> 强调，消毒后必须保留
      expect(html.match(/<(em|b|strong)>/)).toBeTruthy()
    }
  })

  it('点击「预览」打开弹窗，iframe 指向带 preview_template 的同源地址', async () => {
    const wrapper = mountShowcase()
    const cards = wrapper.findAll('.tpl-card')
    const target = cards.find(c => c.text().includes('信息技术'))!
    await target
      .findAll('button')
      .find(b => b.text().includes('预览'))!
      .trigger('click')

    const dlg = wrapper.find('.tpl-dialog')
    expect(dlg.exists()).toBe(true)
    expect(dlg.text()).toContain('信息技术')
    const iframe = dlg.find('iframe')
    expect(iframe.exists()).toBe(true)
    expect(iframe.attributes('src')).toBe(`${window.location.origin}/?preview_template=tech`)
  })

  it('卡片「使用此模板」向父级抛出 select 事件', async () => {
    const wrapper = mountShowcase('consult')
    const cards = wrapper.findAll('.tpl-card')
    const target = cards.find(c => c.text().includes('商贸'))!
    await target
      .findAll('button')
      .find(b => b.text().includes('使用此模板'))!
      .trigger('click')
    expect(wrapper.emitted('select')?.[0]).toEqual(['trade'])
  })

  it('弹窗内「使用此模板」抛出 select 并关闭弹窗；新窗口按钮存在', async () => {
    const wrapper = mountShowcase('consult')
    await wrapper
      .findAll('button')
      .find(b => b.text().includes('预览'))!
      .trigger('click')
    const dlg = wrapper.find('.tpl-dialog')
    const newWindowBtn = dlg.findAll('button').find(b => b.text().includes('在新窗口打开'))
    expect(newWindowBtn).toBeTruthy()

    await dlg
      .findAll('button')
      .find(b => b.text().includes('使用此模板'))!
      .trigger('click')
    // 预览的是第一张卡（管理咨询），emit 的 id 应为该模板
    expect(wrapper.emitted('select')?.[0]).toEqual(['consult'])
    expect(wrapper.find('.tpl-dialog').exists()).toBe(false)
  })
})
