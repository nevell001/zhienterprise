declare global {
  interface Window {
    __APP_LOADING_FALLBACK__?: number
  }
}

export function markAppLoaded(doc: Document = document): void {
  const fallbackTimer = window.__APP_LOADING_FALLBACK__
  if (fallbackTimer) {
    window.clearTimeout(fallbackTimer)
    window.__APP_LOADING_FALLBACK__ = undefined
  }
  doc.body.classList.add('loaded')
}

export function isIgnorableStartupError(error: unknown): boolean {
  const message =
    error instanceof Error
      ? error.message
      : String((error as { message?: unknown })?.message || error || '')

  return (
    message.includes("Cannot read properties of undefined (reading 'on')") ||
    message.includes("Cannot read properties of null (reading 'on')") ||
    message.includes("reading 'on'")
  )
}

export function renderStartupError(error: unknown, doc: Document = document): void {
  markAppLoaded(doc)

  const appRoot = doc.getElementById('app')
  if (!appRoot) return

  const message = error instanceof Error ? error.message : String(error || '未知错误')
  const detailText = error instanceof Error && error.stack ? error.stack : message
  // 跟随当前主题模式（html.dark 由 stores/settings 与 index.html 预置脚本维护），
  // 避免深色用户在启动失败时看到刺眼的纯白错误屏
  const dark = doc.documentElement.classList.contains('dark')
  const palette = dark
    ? {
        pageBg: '#101828',
        pageText: '#e6eaf2',
        cardBg: '#161f31',
        cardBorder: '#2a3648',
        cardShadow: 'rgba(0,0,0,.45)',
        desc: '#9aa7bd',
        detailText: '#fda4af',
        detailBg: '#3b1d2a'
      }
    : {
        pageBg: '#f8fafc',
        pageText: '#172033',
        cardBg: '#ffffff',
        cardBorder: '#d9e2ec',
        cardShadow: 'rgba(15,23,42,.08)',
        desc: '#526173',
        detailText: '#9f1239',
        detailBg: '#fff1f2'
      }
  appRoot.innerHTML = ''
  const panel = doc.createElement('div')
  panel.className = 'app-startup-error'
  panel.style.cssText =
    `min-height:100vh;display:flex;align-items:center;justify-content:center;padding:24px;background-color:${palette.pageBg};color:${palette.pageText};` +
    'font-family:system-ui,-apple-system,BlinkMacSystemFont,"Segoe UI",sans-serif;'

  const card = doc.createElement('div')
  card.style.cssText = `max-width:560px;width:100%;padding:24px;border:1px solid ${palette.cardBorder};border-radius:8px;background-color:${palette.cardBg};box-shadow:0 10px 24px ${palette.cardShadow};`

  const title = doc.createElement('h1')
  title.style.cssText = 'margin:0 0 12px;font-size:20px;line-height:1.4;'
  title.textContent = '应用启动失败'

  const description = doc.createElement('p')
  description.style.cssText = `margin:0 0 12px;font-size:14px;line-height:1.7;color:${palette.desc};`
  description.textContent =
    '前端运行时遇到错误，页面没有正常挂载。请把下面的错误信息发给开发者定位。'

  const detail = doc.createElement('pre')
  detail.style.cssText = `margin:0;white-space:pre-wrap;word-break:break-word;font-size:13px;line-height:1.6;color:${palette.detailText};background-color:${palette.detailBg};border-radius:6px;padding:12px;`
  detail.textContent = detailText

  card.append(title, description, detail)
  panel.appendChild(card)
  appRoot.appendChild(panel)
}
