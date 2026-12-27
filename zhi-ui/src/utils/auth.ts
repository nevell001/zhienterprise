import Cookies from 'js-cookie'

const TokenKey = 'Admin-Token'
const SiteTokenKey = 'Site-Token'
const AuthHintKey = 'Zhi-Auth'

/**
 * 记住我 Cookie 过期天数
 */
const REMEMBER_ME_DAYS = 7

/**
 * 旧版 JS 可读 Token 读取（仅供兼容/测试；HttpOnly 后服务端下发的 Token 读不到）
 */
export function getToken(): string | undefined {
  return Cookies.get(TokenKey)
}

/**
 * 设置管理员 Token
 * @param token - 令牌
 * @param rememberMe - 是否记住我（持久化 Cookie，默认 session 级别）
 */
export function setToken(token: string, rememberMe?: boolean): string | undefined {
  if (rememberMe) {
    return Cookies.set(TokenKey, token, { expires: REMEMBER_ME_DAYS })
  }
  return Cookies.set(TokenKey, token)
}

/**
 * 移除旧版管理员 Token（退出/失效时同时用 clearAuthHint 清登录提示）
 */
export function removeToken(): void {
  Cookies.remove(TokenKey)
}

/**
 * 获取注册用户 Token
 */
export function getSiteToken(): string | undefined {
  return Cookies.get(SiteTokenKey)
}

/**
 * 设置注册用户 Token
 * @param token - 令牌
 * @param rememberMe - 是否记住我（持久化 Cookie，默认 session 级别）
 */
export function setSiteToken(token: string, rememberMe?: boolean): string | undefined {
  if (rememberMe) {
    return Cookies.set(SiteTokenKey, token, { expires: REMEMBER_ME_DAYS })
  }
  return Cookies.set(SiteTokenKey, token)
}

/**
 * 移除注册用户 Token
 */
export function removeSiteToken(): void {
  Cookies.remove(SiteTokenKey)
}

/**
 * 是否有「可能已登录」的非敏感提示 Cookie。
 *
 * 真正的 JWT 存放在 HttpOnly Cookie 里，JS 读不到；该提示只用于路由守卫决定
 * 是否需要向 /auth/user/info 校验一次。伪造它最多换来一次 401 查询与一次清理。
 */
export function getAuthHint(): boolean {
  return Cookies.get(AuthHintKey) === '1'
}

/**
 * 清理登录提示与旧版 JS 可读 Token。HttpOnly 的 JWT 由服务端 /logout 清除；
 * 这里也移除旧 Cookie，确保升级前遗留的令牌不会继续被读取或发送。
 */
export function clearAuthHint(): void {
  Cookies.remove(AuthHintKey)
  Cookies.remove(TokenKey)
  Cookies.remove(SiteTokenKey)
}

/**
 * 删除旧版本 JS 可读的登录令牌 Cookie（升级时强制换用新的 HttpOnly Cookie）。
 * 新 HttpOnly 令牌使用独立名称 Zhi-Token，这里不会触碰它。
 */
export function purgeLegacyTokenCookies(): void {
  Cookies.remove(TokenKey)
  Cookies.remove(SiteTokenKey)
}
