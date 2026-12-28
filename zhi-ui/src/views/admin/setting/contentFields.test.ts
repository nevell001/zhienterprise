import { describe, expect, it } from 'vitest'
import {
  CHANNEL_FIELDS,
  FAQ_FIELDS,
  HONOR_FIELDS,
  METRIC_FIELDS,
  OUTCOME_FIELDS,
  SOLUTION_FIELDS,
  isRequiredFieldMissing
} from './contentFields'

describe('官网内容字段必填校验', () => {
  it('必填字段为空或仅空白时判定缺失', () => {
    const label = METRIC_FIELDS.find(f => f.prop === 'label')!
    expect(isRequiredFieldMissing({ value: '15', label: '' }, label)).toBe(true)
    expect(isRequiredFieldMissing({ value: '15', label: '   ' }, label)).toBe(true)
    expect(isRequiredFieldMissing({ value: '15' }, label)).toBe(true)
    expect(isRequiredFieldMissing({ value: '15', label: '年行业深耕' }, label)).toBe(false)
  })

  it('非必填字段为空不拦截', () => {
    const suffix = OUTCOME_FIELDS.find(f => f.prop === 'suffix')!
    expect(suffix.required).toBeFalsy()
    expect(isRequiredFieldMissing({ mark: '38', label: '交付周期缩短', suffix: '' }, suffix)).toBe(
      false
    )
  })

  it('所有列表的必填字段都覆盖前台解析器的关键字段', () => {
    const requiredProps = (fields: typeof METRIC_FIELDS) =>
      fields.filter(f => f.required).map(f => f.prop)
    expect(requiredProps(METRIC_FIELDS)).toEqual(['value', 'label'])
    expect(requiredProps(OUTCOME_FIELDS)).toEqual(['mark', 'label'])
    expect(requiredProps(SOLUTION_FIELDS)).toEqual(['title', 'desc'])
    expect(requiredProps(HONOR_FIELDS)).toEqual(['name', 'cat'])
    expect(requiredProps(CHANNEL_FIELDS)).toEqual(['name', 'desc'])
    expect(requiredProps(FAQ_FIELDS)).toEqual(['q', 'a'])
  })
})
