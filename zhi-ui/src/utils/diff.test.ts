import { describe, expect, it } from 'vitest'
import { diffLines, groupDiffLines, diffStats, htmlToLines } from './diff'

describe('diffLines 行级对比', () => {
  it('识别新增与删除行', () => {
    const lines = diffLines('a\nb\nc', 'a\nX\nc')
    expect(lines).toEqual([
      { type: 'same', text: 'a' },
      { type: 'del', text: 'b' },
      { type: 'add', text: 'X' },
      { type: 'same', text: 'c' }
    ])
  })

  it('纯新增：旧文本为空', () => {
    expect(diffLines('', 'one\ntwo')).toEqual([
      { type: 'add', text: 'one' },
      { type: 'add', text: 'two' }
    ])
  })

  it('纯删除：新文本为空', () => {
    const stats = diffStats(diffLines('one\ntwo', ''))
    expect(stats).toEqual({ added: 0, removed: 2 })
  })

  it('相同文本全部 same', () => {
    const lines = diffLines('x\ny', 'x\ny')
    expect(lines.every(l => l.type === 'same')).toBe(true)
    expect(diffStats(lines)).toEqual({ added: 0, removed: 0 })
  })

  it('重复行正确对齐（LCS 不贪婪）', () => {
    const stats = diffStats(diffLines('r\nr\nr', 'r\nr'))
    expect(stats).toEqual({ added: 0, removed: 1 })
  })
})

describe('groupDiffLines 连续同类合并', () => {
  it('合并相邻同类行', () => {
    const groups = groupDiffLines([
      { type: 'same', text: 'a' },
      { type: 'add', text: 'b' },
      { type: 'add', text: 'c' },
      { type: 'same', text: 'd' }
    ])
    expect(groups).toEqual([
      { type: 'same', texts: ['a'] },
      { type: 'add', texts: ['b', 'c'] },
      { type: 'same', texts: ['d'] }
    ])
  })
})

describe('htmlToLines HTML 转纯文本行', () => {
  it('块级标签边界转为换行并剥掉全部标签', () => {
    const lines = htmlToLines('<p>第一段</p><p>第二段</p><br>第三行<img src=x>')
    expect(lines.filter(Boolean)).toEqual(['第一段', '第二段', '第三行'])
  })

  it('空输入返回空数组', () => {
    expect(htmlToLines('')).toEqual([])
  })
})
