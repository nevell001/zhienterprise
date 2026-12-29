import { isPathMatch } from '@/utils/validate'

/**
 * 站点公开路径的唯一来源。
 *
 * 三个消费者必须共用这里的配置：
 * - src/router/site.ts：前台页面路由（本文件按它整理，测试校验两者一致）
 * - src/permission.ts：匿名访问白名单 / 登录态前台预加载
 * - src/utils/request.ts：401 时是否按站点前台匿名读取降级
 *
 * nginx.conf / nginx-https.conf 无法导入 TS，SPA 白名单仍需手动同步；
 * nginx.config.test.ts 负责守卫路由与 nginx 配置的一致性。
 */

/**
 * 站点固定公开路径。
 *
 * 含根路由 `/`、历史兼容 `/index`、登录/注册/找回密码/强制改密路由、404 页，
 * 以及 router/site.ts 中所有不带参数的公开页面（meta.preview 的预览路由除外）。
 */
export const SITE_EXACT_PATHS = [
  '/',
  '/index',
  '/login',
  '/force-password',
  '/register',
  '/forgot-password',
  '/news',
  '/business',
  '/solutions',
  '/contact',
  '/about',
  '/honors',
  '/history',
  '/category',
  '/tag',
  '/friend-links/apply',
  '/guestbook',
  '/search',
  '/agreement',
  '/privacy',
  '/404'
] as const

/**
 * 站点动态公开路径模式（router/site.ts 中的带参路由）。
 *
 * `*` 由 isPathMatch 编译为单段 `[^/]*`：`/article` 本身不匹配，`/article/1` 匹配；
 * 多段路径必须显式列出。未发布内容预览 `/preview/*` 不在其中：只允许登录管理员访问。
 */
export const SITE_PREFIX_PATTERNS = [
  '/article/*',
  '/business/*',
  '/solutions/*',
  '/category/*',
  '/tag/*',
  '/page/*'
] as const

/** 站点公开路径的完整匹配模式列表（固定路径 + 动态模式）。 */
export const SITE_PUBLIC_PATH_PATTERNS = [...SITE_EXACT_PATHS, ...SITE_PREFIX_PATTERNS] as const

/** 判断 path 是否为站点公开路径（白名单与 401 前台降级共用同一判定）。 */
export const isSitePublicPath = (path: string): boolean =>
  SITE_PUBLIC_PATH_PATTERNS.some(pattern => isPathMatch(pattern, path))
