<template>
  <div
    class="site-layout"
    :class="{
      'tpl-fixed-nav': isBusinessNavEnabled,
      'tpl-nav-offset': isBusinessNavEnabled && route.path !== '/'
    }"
  >
    <!-- 企业官网模板导航（透明→实底，方案文档 §1.1） -->
    <EnterpriseNav v-if="isBusinessNavEnabled" />
    <!-- 统一顶部导航 -->
    <nav v-else class="site-top-nav">
      <div class="nav-inner">
        <router-link to="/" class="nav-left">
          <img
            v-if="brandLogo"
            :src="brandLogo"
            class="brand-logo brand-logo-img"
            :alt="siteSettings.blog_name || '站点 Logo'"
          />
          <div v-else class="brand-logo">
            {{ siteSettings.blog_name?.charAt(0) || '知' }}
          </div>
          <span class="brand-name">{{ siteSettings.blog_name || '知企建站系统' }}</span>
        </router-link>
        <div class="nav-center">
          <router-link v-for="menu in menus" :key="menu.path" :to="menu.path" class="nav-link">
            {{ menu.name }}
          </router-link>
        </div>
        <div class="nav-right">
          <template v-if="userStore.token && userStore.name">
            <!-- 站内通知铃铛 -->
            <el-popover
              placement="bottom-end"
              :width="340"
              trigger="click"
              :teleported="false"
              @show="handleNotifShow"
            >
              <template #reference>
                <div class="notif-trigger">
                  <el-badge :value="unreadCount" :hidden="unreadCount <= 0" :max="99">
                    <el-icon :size="19"><Bell /></el-icon>
                  </el-badge>
                </div>
              </template>
              <div class="notif-panel">
                <div class="notif-panel-head">
                  <span class="notif-panel-title">通知</span>
                  <el-button
                    v-if="notifications.length > 0"
                    link
                    type="primary"
                    size="small"
                    @click="markAllNotifications"
                  >
                    全部已读
                  </el-button>
                </div>
                <div v-if="notificationLoading" class="notif-empty">加载中…</div>
                <div v-else-if="notifications.length === 0" class="notif-empty">暂无新通知</div>
                <div v-else class="notif-list">
                  <div
                    v-for="n in notifications"
                    :key="n.id"
                    class="notif-item"
                    :class="{ 'is-unread': n.isRead !== 1 }"
                    @click="handleNotifClick(n)"
                  >
                    <div class="notif-item-title">
                      <span v-if="n.isRead !== 1" class="notif-dot"></span>
                      {{ n.title || notifTypeText(n.type) }}
                      <span
                        class="notif-item-delete"
                        role="button"
                        aria-label="删除该通知"
                        @click.stop="removeNotification(n)"
                      >
                        ×
                      </span>
                    </div>
                    <div class="notif-item-content">{{ n.content }}</div>
                    <div class="notif-item-time">{{ formatNotifTime(n.createTime) }}</div>
                  </div>
                </div>
              </div>
            </el-popover>

            <el-dropdown trigger="click" @command="handleUserCommand">
              <div class="user-info">
                <div class="user-avatar-wrapper">
                  <img
                    v-if="userStore.avatar"
                    :src="userStore.avatar"
                    class="user-avatar"
                    alt="用户头像"
                  />
                  <div v-else class="avatar-placeholder">
                    <el-icon :size="16"><UserFilled /></el-icon>
                  </div>
                </div>
                <span class="username">{{ userStore.name }}</span>
                <el-icon class="dropdown-icon">
                  <ArrowDown />
                </el-icon>
              </div>
              <template #dropdown>
                <el-dropdown-menu>
                  <el-dropdown-item v-if="userStore.userType === '00'" @click="goToAdmin">
                    <el-icon><Setting /></el-icon>
                    管理后台
                  </el-dropdown-item>
                  <el-dropdown-item divided command="logout">
                    <el-icon><SwitchButton /></el-icon>
                    退出登录
                  </el-dropdown-item>
                </el-dropdown-menu>
              </template>
            </el-dropdown>
          </template>
          <el-button v-else size="small" type="primary" @click="$router.push('/login')">
            登录
          </el-button>
          <button class="theme-btn" :title="themeModeTooltip" @click="toggleTheme">
            <el-icon :size="18">
              <Monitor v-if="themeMode === 'system'" />
              <Sunny v-else-if="isDark" />
              <Moon v-else />
            </el-icon>
          </button>
          <button
            class="hamburger-btn"
            aria-label="展开菜单"
            :class="{ 'is-open': mobileMenuOpen }"
            @click="mobileMenuOpen = !mobileMenuOpen"
          >
            <el-icon :size="20"><Menu /></el-icon>
          </button>
        </div>
      </div>
      <!-- 移动端下拉菜单 -->
      <div v-show="mobileMenuOpen" class="mobile-nav-menu">
        <router-link
          v-for="m in menus"
          :key="m.path"
          :to="m.path"
          class="mobile-nav-link"
          @click="mobileMenuOpen = false"
        >
          {{ m.name }}
        </router-link>
        <template v-if="userStore.token && userStore.name"></template>
        <router-link v-else to="/login" class="mobile-nav-link" @click="mobileMenuOpen = false">
          登录
        </router-link>
      </div>
    </nav>

    <!-- 子页面内容 -->
    <slot></slot>

    <!-- 企业官网模板页脚（四栏 + 返回顶部） -->
    <EnterpriseFooter v-if="isBusinessNavEnabled" />
    <!-- 统一底部 -->
    <footer v-else-if="isFooterEnabled" class="site-footer">
      <div class="footer-wave">
        <svg viewBox="0 0 1440 60" preserveAspectRatio="none">
          <path
            fill="currentColor"
            d="M0,30L80,25C160,20,320,15,480,20C640,25,800,35,960,30C1120,25,1280,15,1360,10L1440,5L1440,60L1360,60C1280,60,1120,60,960,60C800,60,640,60,480,60C320,60,160,60,80,60L0,60Z"
          />
        </svg>
      </div>
      <div class="footer-inner">
        <div class="footer-brand">
          <img
            v-if="brandLogo"
            :src="brandLogo"
            class="footer-logo footer-logo-img"
            :alt="siteSettings.blog_name || '站点 Logo'"
            loading="lazy"
          />
          <div v-else class="footer-logo">
            {{ siteSettings.blog_name?.charAt(0) || '知' }}
          </div>
          <div class="brand-text">
            <span class="brand-name">{{ siteSettings.blog_name || '知企建站系统' }}</span>
            <p class="brand-desc">
              {{ siteSettings.blog_desc || '分享技术与生活的点滴' }}
            </p>
          </div>
        </div>
        <div class="footer-links">
          <div class="footer-col">
            <h4>快速导航</h4>
            <router-link to="/">首页</router-link>
            <router-link v-if="isCustomHomePage" to="/news">文章</router-link>
            <router-link v-if="isCategoryNavEnabled" to="/category">分类</router-link>
            <router-link v-if="isTagNavEnabled" to="/tag">标签</router-link>
            <router-link to="/about">关于</router-link>
            <router-link v-if="isFriendLinkApplyEnabled" to="/friend-links/apply">
              友链申请
            </router-link>
          </div>
          <div class="footer-col">
            <h4>社交平台</h4>
            <a :href="rssUrl" target="_blank">RSS订阅</a>
          </div>
          <div v-if="friendLinks.length > 0 && isFriendLinkEnabled" class="footer-col">
            <h4>友情链接</h4>
            <a
              v-for="link in friendLinks"
              :key="link.id"
              :href="formatUrl(link.url)"
              target="_blank"
              rel="noopener noreferrer"
              :title="link.description || link.name"
            >
              {{ link.name }}
            </a>
          </div>
        </div>
      </div>
      <div class="footer-bottom">
        <p v-if="isCopyrightEnabled">
          © {{ currentYear }} {{ siteSettings.blog_name || '知企建站系统' }} · 保留所有权利
        </p>
        <p v-if="isBeianEnabled && siteSettings.blog_beian" class="beian-info">
          <a href="https://beian.miit.gov.cn/" target="_blank" rel="noopener noreferrer">
            {{ siteSettings.blog_beian }}
          </a>
        </p>
        <p class="tech-info">Powered by 知企建站系统 & Element Plus</p>
      </div>
    </footer>
  </div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from '@/plugins/element-plus-service'
import { useUserStore } from '@/stores/user'
import { useSettingsStore } from '@/stores/settings'
import { useSiteSettingsStore } from '@/stores/siteSettings'
import {
  Setting,
  UserFilled,
  ArrowDown,
  SwitchButton,
  Monitor,
  Sunny,
  Moon,
  Bell,
  Menu
} from '@element-plus/icons-vue'
import { getFrontFriendLinkList } from '@/api/site/friendLink'
import { getSiteSettingsAnonymous } from '@/api/site/setting'
import { getPublishedPages, type SitePage } from '@/api/site/page'
import {
  getNotificationList,
  getUnreadCount,
  deleteNotifications,
  markAllAsRead,
  markAsRead,
  type SiteNotification
} from '@/api/site/notification'
import { getApiBaseUrl } from '@/utils/index'
import { applySeo, canonicalUrl } from '@/utils/seo'
import { normalizeUploadUrl } from '@/utils/uploadUrl'
import { applySiteAppearanceClasses } from '@/utils/siteAppearance'
import { handleThemeStyle } from '@/utils/theme'
import { buildNavMenus, hasCustomHomePage } from '@/utils/siteNav'
import { injectCustomJs } from '@/utils/customJs'
import { decodeCustomJs } from '@/utils/customJsCodec'
import { removeJsonLd, setJsonLd } from '@/utils/jsonld'
import { createSiteSettingsLoader } from '@/utils/siteSettingsLoader'
import EnterpriseNav from '@/components/enterprise/EnterpriseNav.vue'
import EnterpriseFooter from '@/components/enterprise/EnterpriseFooter.vue'
import {
  normalizeSiteTemplate,
  SITE_TEMPLATE_CLASS_NAMES,
  type SiteTemplateId
} from '@/config/siteTemplates'

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const settingsStore = useSettingsStore()
const siteSettingsStore = useSiteSettingsStore()

const siteSettings = computed(() => siteSettingsStore.siteSettings)
const isDark = computed(() => settingsStore.isDark)
const themeMode = computed(() => settingsStore.themeMode)

/** 统计/第三方脚本：仅前台公开页面注入，预览页与后台不加载 */
let customJsCleanup: (() => void) | null = null

// 站点设置加载失败时不再静默沿用默认值：最多重试 2 次并输出可观测告警，
// 已有成功加载的数据不会被失败响应覆盖（详见 utils/siteSettingsLoader）。
const siteSettingsLoader = createSiteSettingsLoader({
  fetchSettings: () => getSiteSettingsAnonymous(),
  applySettings: settings => siteSettingsStore.updateSiteSettings(settings),
  isFresh: () => Date.now() - (siteSettingsStore.lastUpdate || 0) < 60000
})
const applyCustomJs = () => {
  customJsCleanup?.()
  customJsCleanup = null
  if (
    typeof window === 'undefined' ||
    route.meta.preview === true ||
    new URLSearchParams(window.location.search).has('preview_template')
  )
    return
  const code = String(siteSettingsStore.siteSettings.custom_js || '').trim()
  if (code) customJsCleanup = injectCustomJs(decodeCustomJs(code))
}
watch(() => [siteSettingsStore.siteSettings.custom_js, route.meta.preview], applyCustomJs, {
  immediate: true
})

// 主题模式提示文本
const themeModeTooltip = computed(() => {
  switch (settingsStore.themeMode) {
    case 'system':
      return '跟随系统 (点击切换)'
    case 'dark':
      return '深色模式 (点击切换)'
    case 'light':
      return '浅色模式 (点击切换)'
    default:
      return '主题模式'
  }
})

interface FriendLink {
  id: number
  name: string
  url: string
  logo?: string
  description?: string
}
const friendLinks = ref<FriendLink[]>([])

// 移动端菜单展开状态
const mobileMenuOpen = ref(false)

// 站内通知
const unreadCount = ref(0)
const notifications = ref<SiteNotification[]>([])
const notificationLoading = ref(false)
let notifTimer: ReturnType<typeof setInterval> | null = null

const notifTypeText = (type?: string) => {
  switch (type) {
    case 'comment':
      return '收到新评论'
    case 'reply':
      return '收到回复'
    case 'audit':
      return '评论已通过审核'
    case 'reject':
      return '评论未通过审核'
    default:
      return '新通知'
  }
}

const formatNotifTime = (time?: string) => {
  if (!time) return ''
  const date = new Date(time)
  if (Number.isNaN(date.getTime())) return time
  return date.toLocaleString('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit'
  })
}

const fetchUnreadCount = async () => {
  if (!userStore.token) {
    unreadCount.value = 0
    return
  }
  try {
    const response = await getUnreadCount()
    const count = Number((response && (response as any).data) ?? 0)
    unreadCount.value = Number.isFinite(count) && count > 0 ? count : 0
  } catch {
    unreadCount.value = 0
  }
}

const fetchNotifications = async () => {
  if (!userStore.token) {
    notifications.value = []
    return
  }
  notificationLoading.value = true
  try {
    const response = await getNotificationList({ pageNum: 1, pageSize: 10 })
    const rows = (response && (response as any).rows) || []
    notifications.value = Array.isArray(rows) ? rows : []
  } catch {
    // 静默失败：保持空列表
    notifications.value = []
  } finally {
    notificationLoading.value = false
  }
}

const handleNotifShow = () => {
  fetchNotifications()
  fetchUnreadCount()
}

const handleNotifClick = async (n: SiteNotification) => {
  if (n.isRead !== 1) {
    try {
      await markAsRead([n.id])
      n.isRead = 1
      unreadCount.value = Math.max(0, unreadCount.value - 1)
    } catch {
      // 标记失败不阻断跳转
    }
  }
  if (n.type === 'message') {
    router.push('/admin/message')
  } else if (n.articleId) {
    router.push(`/article/${n.articleId}`)
  }
}

const removeNotification = async (n: SiteNotification) => {
  try {
    await deleteNotifications([n.id])
    notifications.value = notifications.value.filter(item => item.id !== n.id)
    if (n.isRead !== 1) {
      unreadCount.value = Math.max(0, unreadCount.value - 1)
    }
  } catch {
    // 删除失败不阻断面板
  }
}

const markAllNotifications = async () => {
  try {
    await markAllAsRead()
    notifications.value.forEach(n => {
      n.isRead = 1
    })
    unreadCount.value = 0
  } catch {
    // 忽略
  }
}

// 页脚/版权/友链相关开关统一走 store 判定（store.isFeatureEnabled 为全站唯一口径），
// 避免多处判定规则不一致导致“开关不生效”
const isFriendLinkEnabled = computed(() =>
  siteSettingsStore.isFeatureEnabled('friend_link_enabled')
)
const isFriendLinkApplyEnabled = computed(() =>
  siteSettingsStore.isFeatureEnabled('friend_link_apply_enabled')
)
const isFooterEnabled = computed(() => siteSettingsStore.isFeatureEnabled('footer_enabled'))
const isCopyrightEnabled = computed(() => siteSettingsStore.isFeatureEnabled('copyright_enabled'))
const isBeianEnabled = computed(() => siteSettingsStore.isFeatureEnabled('beian_enabled'))
const isGuestbookEnabled = computed(() => siteSettingsStore.isFeatureEnabled('guestbook_enabled'))

// 企业官网模式：home_page_slug 非空时首页被自定义页面接管，文章列表迁到 /news，
// 导航补「文章」入口；分类/标签两个入口由下方开关控制（裁剪导航用）
const isCustomHomePage = computed(() =>
  hasCustomHomePage(siteSettingsStore.siteSettings.home_page_slug)
)
const isCategoryNavEnabled = computed(() =>
  siteSettingsStore.isFeatureEnabled('nav_category_enabled')
)
const isTagNavEnabled = computed(() => siteSettingsStore.isFeatureEnabled('nav_tag_enabled'))
// 企业官网模板模式（home_layout=business）：导航补「核心业务」入口，名称可配
const isBusinessNavEnabled = computed(
  () => String(siteSettingsStore.siteSettings.home_layout || '') === 'business'
)
const businessNavLabel = computed(
  () => String(siteSettingsStore.siteSettings.business_label || '').trim() || '核心业务'
)

const customPages = ref<SitePage[]>([])

// 菜单组装规则在 utils/siteNav.ts（纯函数、与站点前台尺度解耦，便于单测）。
// 「关于」不设固定入口：它就是页面管理里 slug=about 的那一行（是否出现在导航由该行的
// 「导航显示」控制）。行被删/下架时导航与 /about 一并空态，不存在第二数据源。
const menus = computed(() =>
  buildNavMenus({
    customHomePage: isCustomHomePage.value,
    guestbookEnabled: isGuestbookEnabled.value,
    categoryEnabled: isCategoryNavEnabled.value,
    tagEnabled: isTagNavEnabled.value,
    businessEnabled: isBusinessNavEnabled.value,
    businessLabel: businessNavLabel.value,
    contactEnabled: isBusinessNavEnabled.value,
    pages: customPages.value
  })
)

/** 站点 Logo：自定义 site_logo 优先，回退站点头像 blog_avatar（均由站点设置上传） */
const brandLogo = computed(() => {
  const s = siteSettingsStore.siteSettings as Record<string, unknown>
  // 兼容历史绝对地址（容器名/内网 IP）→ 站内相对路径
  return normalizeUploadUrl(s?.site_logo || s?.blog_avatar)
})

const currentYear = computed(() => new Date().getFullYear())

// JSON-LD 结构化数据：Organization + WebSite 随站点设置注入
//（详情页各自注入 Article，面包屑由 SiteBreadcrumb 注入 BreadcrumbList，均随组件卸载移除）
watch(
  () => siteSettingsStore.siteSettings,
  settings => {
    if (!settings?.blog_name) return
    // 测试环境 teardown 后 watcher 仍可能被异步触发，此时 window 已不存在；与 applyCustomJs 同口径守卫
    if (typeof window === 'undefined') return
    const origin = window.location.origin
    const contactPoint: Record<string, unknown> = {
      '@type': 'ContactPoint',
      contactType: 'customer service'
    }
    if (settings.contact_phone) contactPoint.telephone = settings.contact_phone
    setJsonLd('zh-jsonld-organization', {
      '@context': 'https://schema.org',
      '@type': 'Organization',
      name: settings.blog_name,
      description: settings.blog_desc || undefined,
      url: `${origin}/`,
      logo:
        normalizeUploadUrl(
          (settings as Record<string, unknown>).site_logo || settings.blog_avatar
        ) || undefined,
      address: settings.contact_address
        ? { '@type': 'PostalAddress', streetAddress: settings.contact_address }
        : undefined,
      contactPoint: settings.contact_phone ? contactPoint : undefined
    })
    // WebSite + potentialAction 搜索（方案文档 §6.2 首页），搜索关闭时不输出 SearchAction
    setJsonLd('zh-jsonld-website', {
      '@context': 'https://schema.org',
      '@type': 'WebSite',
      name: settings.blog_name,
      url: `${origin}/`,
      potentialAction: siteSettingsStore.isFeatureEnabled('search_enabled')
        ? {
            '@type': 'SearchAction',
            target: {
              '@type': 'EntryPoint',
              urlTemplate: `${origin}/search?q={search_term_string}`
            },
            'query-input': 'required name=search_term_string'
          }
        : undefined
    })
  },
  { immediate: true }
)

// 企业官网模板模式：给 <html> 挂企业主题与行业模板类，仅前台生效，离开公开站点摘除
const siteTemplateId = computed(() =>
  normalizeSiteTemplate(siteSettingsStore.siteSettings.site_template)
)

watch([isBusinessNavEnabled, siteTemplateId], applySiteAppearance, { immediate: true })

// 主题颜色：公开设置接口现在会下发 theme_color，匿名访客/无 system:config 权限的
// 用户也能在前台看到后台配置的主题色（此前只有登录管理员能拿到）。
// 企业官网模板作用域会通过 !important 覆盖成模板主色，因此这里不影响行业模板。
watch(
  () => String(siteSettingsStore.siteSettings.theme_color || '').trim(),
  themeColor => {
    if (themeColor) handleThemeStyle(themeColor)
  },
  { immediate: true }
)

function applySiteAppearance([enabled, tplId]: [boolean, SiteTemplateId]) {
  applySiteAppearanceClasses(document.documentElement.classList, enabled, tplId)
}

onBeforeUnmount(() => {
  const root = document.documentElement.classList
  root.remove('theme-enterprise', 'tpl-site')
  SITE_TEMPLATE_CLASS_NAMES.forEach(cn => root.remove(cn))
  removeJsonLd('zh-jsonld-organization')
  removeJsonLd('zh-jsonld-website')
})

const rssUrl = computed(() => {
  const baseUrl = getApiBaseUrl()
  return `${baseUrl}/api/rss`
})

const formatUrl = (url: string) => {
  if (!url) return ''
  if (!url.startsWith('http://') && !url.startsWith('https://')) return 'https://' + url
  return url
}

const toggleTheme = () => {
  settingsStore.toggleTheme()
}

// 路由变化时收起移动端菜单
watch(
  () => router.currentRoute.value.path,
  () => {
    mobileMenuOpen.value = false
    applyDefaultSeo()
  }
)

// 站点设置加载后应用默认 SEO
watch(siteSettings, () => {
  applyDefaultSeo()
})

const applyDefaultSeo = () => {
  const s = (siteSettings.value as any) || {}
  const siteName = s.blog_name || '知企建站系统'
  const siteDesc = s.blog_desc || ''
  applySeo({
    title: s.seo_title || (siteDesc ? `${siteName} - ${siteDesc}` : siteName),
    description: s.seo_description || siteDesc,
    keywords: s.blog_keywords || '',
    canonical: canonicalUrl(s.seo_canonical_url),
    robots: s.seo_robots || '',
    favicon: s.seo_favicon || ''
  })
}

const goToAdmin = () => {
  router.push('/admin/article')
}

const handleUserCommand = async (command: string) => {
  if (command === 'logout') {
    try {
      await ElMessageBox.confirm('确定要退出登录吗？', '提示', {
        confirmButtonText: '确定',
        cancelButtonText: '取消',
        type: 'warning'
      })
      await userStore.logOut()
      ElMessage.success('已退出登录')
      router.push('/')
    } catch {
      // User cancelled
    }
  }
}

onMounted(() => {
  // 加载站点设置：页脚/版权/友链开关依赖它，而本组件在所有前台页面都会渲染，
  // 必须自行拉取，不能依赖各页面各自加载
  fetchSiteSettings()

  // 加载友情链接
  fetchFriendLinks()

  // 加载自定义页面导航入口
  fetchPublishedPages()

  // 登录用户：拉取未读通知并定时刷新
  if (userStore.token) {
    fetchUnreadCount()
    notifTimer = setInterval(fetchUnreadCount, 30000)
  }
})

onBeforeUnmount(() => {
  siteSettingsLoader.dispose()
  customJsCleanup?.()
  customJsCleanup = null
  if (notifTimer) {
    clearInterval(notifTimer)
    notifTimer = null
  }
})

function fetchFriendLinks() {
  getFrontFriendLinkList()
    .then(response => {
      const list = (response && (response.data || response)) as FriendLink[] | undefined
      friendLinks.value = Array.isArray(list) ? list : []
    })
    .catch(() => {
      friendLinks.value = []
    })
}

/** 拉取公开站点设置（60 秒内已拉过则复用，避免与页面自身的加载重复请求） */
function fetchSiteSettings() {
  void siteSettingsLoader.load()
}

function fetchPublishedPages() {
  getPublishedPages()
    .then(response => {
      const list = response?.data
      customPages.value = Array.isArray(list) ? list : []
    })
    .catch(() => {
      customPages.value = []
    })
}
</script>

<style scoped src="./SiteLayout.css"></style>
