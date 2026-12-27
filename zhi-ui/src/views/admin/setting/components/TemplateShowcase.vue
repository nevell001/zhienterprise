<template>
  <div class="tpl-showcase">
    <div class="tpl-grid">
      <div
        v-for="t in templates"
        :key="t.id"
        class="tpl-card"
        :class="{ active: t.id === modelValue }"
        :style="{ '--t-color': t.color }"
      >
        <!-- 大图预览：用模板自己的主色 / 母题 / 文案实时渲染（非静态截图） -->
        <div class="tpl-shot" aria-hidden="true">
          <div class="shot-nav">
            <span class="shot-logo"></span>
            <span class="shot-link"></span>
            <span class="shot-link short"></span>
            <span class="shot-link short"></span>
            <span class="shot-cta"></span>
          </div>
          <div class="shot-hero">
            <div class="shot-copy">
              <span class="shot-eyebrow">{{ t.hero.eyebrow }}</span>
              <!-- eslint-disable-next-line vue/no-v-html -->
              <div class="shot-title" v-html="shotTitleHtml(t)"></div>
              <p class="shot-sub">{{ t.hero.subtitle }}</p>
              <div class="shot-btn-row">
                <span class="shot-btn primary"></span>
                <span class="shot-btn ghost"></span>
              </div>
            </div>
            <div class="shot-art">
              <!-- eslint-disable-next-line vue/no-v-html -->
              <div class="shot-motif" v-html="t.motif(t.color)"></div>
            </div>
          </div>
          <div class="shot-body">
            <span class="shot-stripe"></span>
            <span class="shot-stripe"></span>
            <span class="shot-stripe"></span>
          </div>
        </div>

        <div class="tpl-meta">
          <div class="tpl-name-row">
            <span class="tpl-dot" :style="{ background: t.color }"></span>
            <span class="tpl-name">{{ t.name }}</span>
            <el-tag v-if="t.id === modelValue" size="small" type="success">当前使用</el-tag>
          </div>
          <p class="tpl-industry">{{ t.industry }}</p>
          <div class="tpl-actions">
            <el-button size="small" @click="openPreview(t)">预览</el-button>
            <el-button
              size="small"
              type="primary"
              :disabled="disabled || t.id === modelValue"
              :loading="loadingId === t.id"
              @click="emit('select', t.id)"
            >
              使用此模板
            </el-button>
          </div>
        </div>
      </div>
    </div>

    <!-- 模板预览：同源 iframe + ?preview_template= 覆盖（仅本会话视觉生效，不写库） -->
    <el-dialog
      v-model="previewVisible"
      :title="`模板预览 · ${previewTemplate?.name || ''}`"
      width="90%"
      top="3vh"
      destroy-on-close
    >
      <div class="preview-frame-wrap">
        <iframe
          v-if="previewUrl"
          :src="previewUrl"
          class="preview-frame"
          title="行业模板预览"
        ></iframe>
      </div>
      <template #footer>
        <el-button @click="openInNewWindow">在新窗口打开</el-button>
        <el-button
          type="primary"
          :disabled="disabled || !previewTemplate || previewTemplate.id === modelValue"
          :loading="!!previewTemplate && loadingId === previewTemplate.id"
          @click="useFromPreview"
        >
          使用此模板
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed } from 'vue'
import { SITE_TEMPLATES, type SiteTemplate } from '@/config/siteTemplates'
import { sanitizeHtml } from '@/utils/sanitize'

withDefaults(defineProps<{ modelValue: string; disabled?: boolean; loadingId?: string }>(), {
  disabled: false,
  loadingId: ''
})
const emit = defineEmits<{ (e: 'select', id: string): void }>()

const templates = SITE_TEMPLATES

/** 与前台 HeroSection 同一消毒口径：标题文案仅放行换行与行内强调标签 */
const shotTitleHtml = (t: SiteTemplate) =>
  sanitizeHtml(t.hero.titleHtml, {
    ALLOWED_TAGS: ['br', 'em', 'strong', 'b', 'i', 'u'],
    ALLOWED_ATTR: []
  })

const previewVisible = ref(false)
const previewTemplate = ref<SiteTemplate | null>(null)
const previewUrl = computed(() =>
  previewTemplate.value
    ? `${window.location.origin}/?preview_template=${previewTemplate.value.id}`
    : ''
)

function openPreview(t: SiteTemplate) {
  previewTemplate.value = t
  previewVisible.value = true
}

function openInNewWindow() {
  if (previewUrl.value) window.open(previewUrl.value, '_blank')
}

function useFromPreview() {
  if (previewTemplate.value) {
    emit('select', previewTemplate.value.id)
    previewVisible.value = false
  }
}
</script>

<style scoped>
.tpl-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(420px, 1fr));
  gap: var(--mo-sp-6, 24px);
}

.tpl-card {
  overflow: hidden;
  border: 2px solid transparent;
  border-radius: 10px;
  background: var(--el-bg-color);
  transition:
    border-color 0.2s ease,
    box-shadow 0.2s ease;
}

.tpl-card:hover {
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.08);
}

.tpl-card.active {
  border-color: var(--el-color-success);
}

/* ---------- 大图（迷你 Hero） ---------- */
.tpl-shot {
  overflow: hidden;
  aspect-ratio: 16 / 10;
  background: linear-gradient(135deg, color-mix(in srgb, var(--t-color) 10%, #fff), #fff 55%);
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.shot-nav {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 16px;
}

.shot-logo {
  width: 54px;
  height: 10px;
  border-radius: 999px;
  background: var(--t-color);
}

.shot-link {
  width: 34px;
  height: 7px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--t-color) 22%, #dfe3ea);
}

.shot-link.short {
  width: 24px;
}

.shot-cta {
  width: 46px;
  height: 14px;
  margin-left: auto;
  border-radius: 999px;
  background: var(--t-color);
  opacity: 0.85;
}

.shot-hero {
  display: flex;
  gap: 12px;
  align-items: center;
  padding: 12px 18px 8px;
}

.shot-copy {
  flex: 1.2;
  min-width: 0;
}

.shot-eyebrow {
  display: inline-block;
  padding: 2px 8px;
  border-radius: 999px;
  font-size: 10px;
  color: var(--t-color);
  background: color-mix(in srgb, var(--t-color) 12%, #fff);
}

.shot-title {
  margin: 6px 0 4px;
  font-size: 17px;
  font-weight: 700;
  line-height: 1.25;
  color: color-mix(in srgb, var(--t-color) 55%, #101828);
}

.shot-title :deep(em) {
  font-style: normal;
  color: var(--t-color);
}

.shot-sub {
  margin: 0;
  overflow: hidden;
  font-size: 11px;
  color: #667085;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.shot-btn-row {
  display: flex;
  gap: 6px;
  margin-top: 8px;
}

.shot-btn {
  width: 52px;
  height: 15px;
  border-radius: 4px;
}

.shot-btn.primary {
  background: var(--t-color);
}

.shot-btn.ghost {
  border: 1px solid color-mix(in srgb, var(--t-color) 40%, #fff);
  background: #fff;
}

.shot-art {
  flex: 1;
  min-width: 0;
}

.shot-motif {
  pointer-events: none;
}

.shot-motif :deep(svg) {
  width: 100%;
  height: auto;
}

.shot-body {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 10px 18px 14px;
}

.shot-stripe {
  height: 8px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--t-color) 8%, #eef0f4);
}

.shot-stripe:nth-child(2) {
  width: 78%;
}

.shot-stripe:nth-child(3) {
  width: 56%;
}

/* ---------- 元信息与操作 ---------- */
.tpl-meta {
  padding: 12px 16px 14px;
}

.tpl-name-row {
  display: flex;
  gap: 8px;
  align-items: center;
}

.tpl-dot {
  flex: none;
  width: 10px;
  height: 10px;
  border-radius: 999px;
}

.tpl-name {
  font-weight: 600;
}

.tpl-industry {
  margin: 6px 0 10px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/* ---------- 预览弹窗 ---------- */
.preview-frame-wrap {
  height: calc(80vh - 60px);
}

.preview-frame {
  width: 100%;
  height: 100%;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
}
</style>
