<template>
  <div ref="rootEl" class="tpl-site enterprise-home mo-home-page" :class="tpl.className">
    <!-- ① Hero：Eyebrow → 主标题 → 副标题 → 双 CTA → 母题主视觉 → 信任指标条 -->
    <header class="eh-hero">
      <div class="eh-wrap eh-hero-grid">
        <div class="rv">
          <span class="eyebrow">{{ tpl.hero.eyebrow }}</span>
          <!-- titleHtml 为仓库内置静态配置（siteTemplates.ts），非用户输入 -->
          <!-- eslint-disable-next-line vue/no-v-html -->
          <h1 class="eh-title" v-html="tpl.hero.titleHtml"></h1>
          <p class="eh-sub">{{ tpl.hero.subtitle }}</p>
          <div class="eh-cta">
            <router-link class="btn-p" to="/business">
              了解我们的业务
              <svg width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
                <path
                  d="M3 8h10M9 4l4 4-4 4"
                  stroke="currentColor"
                  stroke-width="1.5"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                />
              </svg>
            </router-link>
            <router-link class="btn-s" to="/contact">预约咨询</router-link>
          </div>
          <div class="metrics">
            <div v-for="m in siteMetrics" :key="m.label" class="metric">
              <b :data-count-up="m.value">{{ m.value }}</b>
              <span>{{ m.label }}</span>
            </div>
          </div>
        </div>
        <!-- 自定义 Banner 优先（站点设置 → 站点信息 → 首页 Banner），未配置回退模板母题插画 -->
        <div v-if="bannerUrls.length" class="hero-viz hero-banner rv d1">
          <BannerCarousel :images="bannerUrls" :label="`${settings.blog_name || '首页'} Banner`" />
        </div>
        <!-- eslint-disable-next-line vue/no-v-html -->
        <div v-else class="hero-viz rv d1" v-html="motifSvg"></div>
      </div>
    </header>

    <!-- ② 核心业务总览：两条业务线卡片（列表项接入核心业务内容，空时回退占位） -->
    <section class="pad surface">
      <div class="eh-wrap">
        <div class="tpl-sec-head rv">
          <div class="sec-tag">核心业务</div>
          <h2>两条业务线，覆盖你的完整链路</h2>
          <p>产品解决「用什么」，服务解决「怎么落地」。两者共用一套方法论，互为支撑。</p>
        </div>
        <div class="biz">
          <div
            v-for="(card, ci) in bizCards"
            :key="card.title"
            class="biz-card rv"
            :class="`d${ci}`"
          >
            <div class="ico" aria-hidden="true">
              <svg width="22" height="22" viewBox="0 0 22 22" fill="none">
                <path
                  :d="card.iconPath"
                  stroke="currentColor"
                  stroke-width="1.5"
                  stroke-linejoin="round"
                />
                <path
                  d="M11 2l8 4.5v9L11 20l-8-4.5v-9L11 2z"
                  stroke="currentColor"
                  stroke-width="1.5"
                  stroke-linejoin="round"
                />
              </svg>
            </div>
            <h3>{{ card.title }}</h3>
            <p>{{ card.desc }}</p>
            <ul class="biz-list">
              <li
                v-for="item in card.items"
                :key="item.label"
                :class="{ clickable: item.id }"
                @click="item.id && goBusinessItem(item)"
              >
                {{ item.label }}
                <svg width="15" height="15" viewBox="0 0 15 15" fill="none" aria-hidden="true">
                  <path
                    d="M3 7.5h9M8 4l3.5 3.5L8 11"
                    stroke="currentColor"
                    stroke-width="1.5"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  />
                </svg>
              </li>
            </ul>
          </div>
        </div>
      </div>
    </section>

    <!-- ③ 解决方案精选：行业方案卡，插画随模板变化 -->
    <section class="pad">
      <div class="eh-wrap">
        <div class="tpl-sec-head rv">
          <div class="sec-tag">解决方案</div>
          <h2>{{ tpl.solutionsTitle }}</h2>
          <p>每个方案都基于真实业务场景，包含客户挑战、方案架构、实施路径与可量化成果。</p>
        </div>
        <div class="sol">
          <div
            v-for="(item, si) in solutions"
            :key="item.title"
            class="sol-card rv"
            :class="`d${si % 4}`"
          >
            <div class="num">{{ String(si + 1).padStart(2, '0') }} / 行业</div>
            <h3>{{ item.title }}</h3>
            <p>{{ item.desc }}</p>
            <router-link class="lnk" to="/business">
              查看方案
              <svg width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
                <path
                  d="M3 8h10M9 4l4 4-4 4"
                  stroke="currentColor"
                  stroke-width="1.5"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                />
              </svg>
            </router-link>
            <!-- eslint-disable-next-line vue/no-v-html -->
            <svg
              class="sol-art"
              viewBox="0 0 200 200"
              fill="none"
              aria-hidden="true"
              v-html="tpl.art"
            />
          </div>
        </div>
      </div>
    </section>

    <!-- ④ 数据成果（深色区块，占位文案见 siteTemplates.ts） -->
    <section class="pad dark">
      <div class="eh-wrap">
        <div class="tpl-sec-head rv">
          <div class="sec-tag">数据成果</div>
          <h2>可量化的改变</h2>
          <p>我们只把能被验证的数字写进这里。</p>
        </div>
        <div class="numgrid rv d1">
          <div v-for="o in outcomes" :key="o.label" class="numcell">
            <b>
              <i :data-count-up="o.mark">{{ o.mark }}</i>
              {{ o.suffix }}
            </b>
            <span>{{ o.label }}</span>
          </div>
        </div>
      </div>
    </section>

    <!-- ⑤ 客户与案例：Logo 墙（接入友链数据，不足回退占位；受 friend_link_enabled 控制） -->
    <section v-if="friendLinkEnabled" class="pad surface">
      <div class="eh-wrap">
        <div class="tpl-sec-head rv">
          <div class="sec-tag">客户与案例</div>
          <h2>他们已经在用</h2>
        </div>
        <div class="logos rv">
          <div v-for="name in partnerNames" :key="name" class="logocell">{{ name }}</div>
        </div>
      </div>
    </section>

    <!-- ⑥ 新闻动态：头条 + 两小条（接入资讯内容） -->
    <section class="pad">
      <div class="eh-wrap">
        <div class="tpl-sec-head eh-head-row rv">
          <div>
            <div class="sec-tag">新闻动态</div>
            <h2>最近在做什么</h2>
          </div>
          <router-link class="lnk" to="/news">
            更多动态
            <svg width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
              <path
                d="M3 8h10M9 4l4 4-4 4"
                stroke="currentColor"
                stroke-width="1.5"
                stroke-linecap="round"
                stroke-linejoin="round"
              />
            </svg>
          </router-link>
        </div>
        <div v-if="newsItems.length" class="news">
          <article
            v-for="(item, ni) in newsItems"
            :key="item.id"
            class="n-card rv"
            :class="`d${ni % 3}`"
            @click="goNewsItem(item)"
          >
            <div class="n-thumb">
              <img
                v-if="item.coverUrl"
                :src="item.coverUrl"
                :alt="item.title"
                loading="lazy"
                decoding="async"
              />
              <svg
                v-else
                width="56"
                height="56"
                viewBox="0 0 56 56"
                fill="none"
                opacity=".5"
                aria-hidden="true"
              >
                <rect
                  x="14"
                  y="14"
                  width="28"
                  height="28"
                  rx="8"
                  stroke="currentColor"
                  stroke-width="1.5"
                />
                <path
                  d="M20 28h16"
                  stroke="currentColor"
                  stroke-width="1.5"
                  stroke-linecap="round"
                />
              </svg>
            </div>
            <div class="n-body">
              <h3>{{ item.title }}</h3>
              <div class="n-meta">
                <span class="tag">企业动态</span>
                <span>{{ formatDate(item.createTime) }}</span>
              </div>
            </div>
          </article>
        </div>
        <p v-else class="eh-empty rv">暂无动态，发布资讯后将在这里展示</p>
      </div>
    </section>

    <!-- ⑦ 转化区块（深色 + 网格背景图形） -->
    <section class="cta pad">
      <svg class="cta-bg" viewBox="0 0 1440 400" preserveAspectRatio="none" aria-hidden="true">
        <g stroke="currentColor" stroke-width="1" fill="none">
          <path
            d="M0 80h1440M0 200h1440M0 320h1440M120 0v400M400 0v400M680 0v400M960 0v400M1240 0v400"
          />
        </g>
      </svg>
      <div class="eh-wrap eh-cta-inner">
        <h2 class="rv">把下一步交给我们</h2>
        <p class="rv d1">一个小时的免费诊断，换一份可执行的问题清单。</p>
        <div class="rv d2 eh-cta-btns">
          <router-link class="btn-p" to="/contact">
            预约咨询
            <svg width="16" height="16" viewBox="0 0 16 16" fill="none" aria-hidden="true">
              <path
                d="M3 8h10M9 4l4 4-4 4"
                stroke="currentColor"
                stroke-width="1.5"
                stroke-linecap="round"
                stroke-linejoin="round"
              />
            </svg>
          </router-link>
          <router-link class="btn-d" to="/about">了解我们</router-link>
        </div>
      </div>
    </section>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getArticleList } from '@/api/site'
import type { Article } from '@/types'
import { getFrontFriendLinkList } from '@/api/site/friendLink'
import { useSiteSettingsStore } from '@/stores/siteSettings'
import BannerCarousel from '@/components/BannerCarousel.vue'
import { parseBannerUrls } from '@/utils/uploadUrl'
import { getSiteTemplate } from '@/config/siteTemplates'
import { articleDetailPath } from '@/utils/articlePath'
import { getHomeSolutions, getSiteMetrics, getSiteOutcomes } from '@/utils/siteContent'
import { useScrollReveal } from '@/composables/useScrollReveal'
import { useCountUp } from '@/composables/useCountUp'
import { parseTime } from '@/utils/zhi'
import { logger } from '@/utils/logger'

const router = useRouter()
const siteSettingsStore = useSiteSettingsStore()
const settings = computed(() => siteSettingsStore.siteSettings)
const friendLinkEnabled = computed(() => siteSettingsStore.isFeatureEnabled('friend_link_enabled'))

// 官网内容（管理后台「官网内容」页签维护；缺失/损坏回退内置占位）
const siteMetrics = computed(() => getSiteMetrics(settings.value?.site_metrics))
const outcomes = computed(() => getSiteOutcomes(settings.value?.site_outcomes))
const solutions = computed(() => getHomeSolutions(settings.value?.home_solutions))

/** 当前行业模板（站点设置 site_template，非法值回退默认） */
const tpl = computed(() => getSiteTemplate(settings.value.site_template))
/** 首页 Banner 大图（站点设置上传）；为空时回退模板母题插画 */
// 首页 Banner 支持多图（逗号分隔）：单图直接展示，多图自动轮播
const bannerUrls = computed(() =>
  parseBannerUrls((settings.value as Record<string, unknown>)?.site_banner)
)

const motifSvg = computed(() => tpl.value.motif(tpl.value.color))

const rootEl = ref<HTMLElement | null>(null)
useScrollReveal(rootEl)
// 信任指标条与数据成果：进入视口后数字从 0 滚动到目标值（方案文档 §2.3/§3.1）
useCountUp(rootEl)

/* ---------- 数据：核心业务 / 新闻动态 / 合作伙伴 ---------- */

const businessItems = ref<Article[]>([])
const newsItems = ref<Article[]>([])
const partnerNames = ref<string[]>([])

const FALLBACK_PARTNERS = [
  '客户 A',
  '客户 B',
  '客户 C',
  '客户 D',
  '客户 E',
  '客户 F',
  '客户 G',
  '客户 H'
]

/** 核心业务两卡的列表项：优先用真实业务条目，空数据回退模板占位 */
const bizCards = computed(() => {
  const half = Math.ceil(businessItems.value.length / 2) || 3
  const toItems = (list: Article[], fallback: string[]) => {
    const items = list
      .map(a => ({ id: a.id, label: a.title || '', slug: a.slug, articleType: a.articleType }))
      .filter(i => i.label)
    return items.length > 0 ? items : fallback.map(label => ({ id: undefined, label }))
  }
  return [
    {
      ...tpl.value.biz.one,
      iconPath: 'M11 6v10M6 11h10',
      items: toItems(businessItems.value.slice(0, half), tpl.value.biz.fallbackItems)
    },
    {
      ...tpl.value.biz.two,
      iconPath: 'M11 6.5v9M6.5 11h9',
      items: toItems(businessItems.value.slice(half, half + 3), tpl.value.biz.fallbackItems)
    }
  ]
})

onMounted(async () => {
  const [business, news, partners] = await Promise.allSettled([
    getArticleList({ pageNum: 1, pageSize: 6, articleType: 'business' }),
    getArticleList({ pageNum: 1, pageSize: 3, articleType: 'news' }),
    friendLinkEnabled.value ? getFrontFriendLinkList() : Promise.resolve(null)
  ])
  if (business.status === 'fulfilled' && business.value?.code === 200) {
    businessItems.value = (business.value.rows || []) as Article[]
  }
  if (news.status === 'fulfilled' && news.value?.code === 200) {
    newsItems.value = (news.value.rows || []) as Article[]
  }
  if (friendLinkEnabled.value && partners.status === 'fulfilled' && partners.value) {
    // 友链接口结构宽松处理：数组或 {rows} 均可，只取名称
    const raw: unknown = partners.value
    const list: unknown = Array.isArray(raw)
      ? raw
      : ((raw as { data?: unknown[]; rows?: unknown[] })?.data ??
        (raw as { data?: unknown[]; rows?: unknown[] })?.rows ??
        [])
    const names = (Array.isArray(list) ? list : [])
      .map((item: unknown) => String((item as { name?: unknown })?.name ?? '').trim())
      .filter(Boolean)
      .slice(0, 8)
    if (names.length > 0) {
      // 不足 8 个时用占位补齐网格（设计稿 Logo 墙固定 8 格）
      partnerNames.value = [...names, ...FALLBACK_PARTNERS.slice(names.length)]
    }
  }
  if (friendLinkEnabled.value && partnerNames.value.length === 0) {
    partnerNames.value = FALLBACK_PARTNERS
  }
})

const formatDate = (date?: string) => (date ? parseTime(date, '{y}-{m}-{d}') : '')
const goBusinessItem = (item?: { id?: number; slug?: string; articleType?: string }) =>
  item?.id && router.push(articleDetailPath(item))
const goNewsItem = (item?: Article) => item && router.push(articleDetailPath(item))
</script>

<style scoped src="./EnterpriseHome.css"></style>
