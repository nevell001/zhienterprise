/**
 * 轻量行级 diff（修订对比用）：LCS 对齐两段文本的行，产出统一视图序列。
 *
 * <p>设计取舍：文章修订对比按「剥离 HTML 后的纯文本行」比较，不做词内对齐；
 * 规模上限是几百行的长文，O(n*m) 的 DP 在该规模下耗时毫秒级，无需引入三方库。</p>
 */

export interface DiffLine {
  type: 'same' | 'add' | 'del'
  text: string
}

/**
 * 行级 diff：old 侧独有 → del；new 侧独有 → add；两侧共有 → same
 */
export function diffLines(oldText: string, newText: string): DiffLine[] {
  const a = splitLines(oldText)
  const b = splitLines(newText)
  const n = a.length
  const m = b.length

  // LCS 长度表
  const dp: number[][] = Array.from({ length: n + 1 }, () => new Array<number>(m + 1).fill(0))
  for (let i = n - 1; i >= 0; i--) {
    for (let j = m - 1; j >= 0; j--) {
      dp[i][j] = a[i] === b[j] ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1])
    }
  }

  const result: DiffLine[] = []
  let i = 0
  let j = 0
  while (i < n && j < m) {
    if (a[i] === b[j]) {
      result.push({ type: 'same', text: a[i] })
      i++
      j++
    } else if (dp[i + 1][j] >= dp[i][j + 1]) {
      result.push({ type: 'del', text: a[i] })
      i++
    } else {
      result.push({ type: 'add', text: b[j] })
      j++
    }
  }
  while (i < n) {
    result.push({ type: 'del', text: a[i] })
    i++
  }
  while (j < m) {
    result.push({ type: 'add', text: b[j] })
    j++
  }
  return result
}

/** 连续同类行合并（渲染时减少重复行块） */
export function groupDiffLines(
  lines: DiffLine[]
): Array<{ type: DiffLine['type']; texts: string[] }> {
  const groups: Array<{ type: DiffLine['type']; texts: string[] }> = []
  for (const line of lines) {
    const last = groups[groups.length - 1]
    if (last && last.type === line.type) {
      last.texts.push(line.text)
    } else {
      groups.push({ type: line.type, texts: [line.text] })
    }
  }
  return groups
}

/** diff 统计：新增行数 / 删除行数 */
export function diffStats(lines: DiffLine[]): { added: number; removed: number } {
  let added = 0
  let removed = 0
  for (const line of lines) {
    if (line.type === 'add') added++
    if (line.type === 'del') removed++
  }
  return { added, removed }
}

/**
 * HTML → 纯文本行：块级标签边界转行，剥掉全部标签
 * （修订对比只关心内容变化，标记差异不进入对比）
 */
export function htmlToLines(html: string): string[] {
  const withBreaks = String(html || '')
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<\/(p|div|h[1-6]|li|tr|blockquote|pre)>/gi, '\n')
  const text = withBreaks.replace(/<[^>]*>/g, '')
  if (text === '') return []
  return text.split('\n').map(line => line.trim())
}

function splitLines(text: string): string[] {
  const t = String(text || '')
  return t === '' ? [] : t.split('\n')
}
