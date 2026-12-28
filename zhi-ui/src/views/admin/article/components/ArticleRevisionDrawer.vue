<template>
  <el-drawer
    :model-value="modelValue"
    title="修订历史"
    size="min(560px, 94vw)"
    append-to-body
    class="rev-drawer"
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div v-loading="loading" class="rev-history">
      <p class="rev-scope-tip">
        恢复历史版本只替换标题、正文、摘要、封面、分类、SEO、slug、结构化字段与标签快照；
        不改变当前内容类型、发布状态、置顶、推荐和定时发布时间。旧版本没有标签快照时保留当前标签。
      </p>
      <el-empty
        v-if="!loading && revisions.length === 0"
        description="暂无历史版本，保存文章后自动记录"
      />
      <ul v-else class="rev-list">
        <li v-for="item in revisions" :key="item.id" class="rev-item">
          <div class="rev-main">
            <div class="rev-title">v{{ item.revisionNo }} · {{ item.title }}</div>
            <div class="rev-meta">
              {{ item.editorName || '未知编辑' }}
              <span v-if="item.createTime">· {{ item.createTime }}</span>
            </div>
          </div>
          <div class="rev-actions">
            <el-button class="rev-view" link type="primary" @click="openDetail(item)">
              查看
            </el-button>
            <el-button
              v-hasPermi="['zhi:article:edit']"
              class="rev-restore"
              link
              type="warning"
              :loading="restoringId === item.id"
              @click="handleRestore(item)"
            >
              恢复
            </el-button>
          </div>
        </li>
      </ul>
    </div>
  </el-drawer>

  <el-dialog v-model="detailVisible" :title="detailTitle" width="min(820px, 94vw)" append-to-body>
    <div v-if="detail" class="rev-detail">
      <p class="rev-detail-meta">
        v{{ detail.revisionNo }} · {{ detail.editorName || '未知编辑' }}
        <span v-if="detail.createTime">· {{ detail.createTime }}</span>
        <el-button
          class="rev-compare-btn"
          link
          type="primary"
          size="small"
          :loading="diffLoading"
          @click="toggleCompare"
        >
          {{ compareMode ? '查看原文' : '与当前版本对比' }}
        </el-button>
      </p>
      <h3 class="rev-detail-title">{{ detail.title }}</h3>
      <p v-if="detail.summary" class="rev-detail-summary">{{ detail.summary }}</p>
      <div v-if="diffError" class="rev-diff-error">{{ diffError }}</div>

      <template v-if="compareMode">
        <template v-if="!diffError">
          <p class="rev-diff-stats">
            修订版
            <span class="stat-del">−{{ diffStat.removed }}</span>
            /
            <span class="stat-add">+{{ diffStat.added }}</span>
            行（相对当前版本；红=修订版独有，绿=当前版本独有）
          </p>
          <div class="rev-diff">
            <div
              v-for="(group, gi) in diffGroups"
              :key="gi"
              class="diff-group"
              :class="`diff-${group.type}`"
            >
              <span class="diff-mark">
                {{ group.type === 'del' ? '−' : group.type === 'add' ? '+' : ' ' }}
              </span>
              <div class="diff-lines">
                <div v-for="(text, ti) in group.texts" :key="ti" class="diff-line">
                  {{ text || ' ' }}
                </div>
              </div>
            </div>
            <div v-if="diffGroups.length === 0" class="diff-empty">两个版本内容一致</div>
          </div>
        </template>
      </template>
      <div v-else class="rev-detail-content" v-html="detailHtml"></div>
    </div>
  </el-dialog>
</template>

<script setup lang="ts">
import {
  listArticleRevisions,
  getArticleRevision,
  restoreArticleRevision
} from '@/api/admin/article'
import type { ArticleRevision } from '@/types/api'
import { sanitizeArticleContent } from '@/utils/sanitize'
import { getArticle } from '@/api/admin/article'
import { diffLines, groupDiffLines, diffStats, htmlToLines, type DiffLine } from '@/utils/diff'
import { ElMessage, ElMessageBox } from '@/plugins/element-plus-service'

const props = defineProps<{
  modelValue: boolean
  articleId?: number | null
}>()

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void
  (e: 'restored'): void
}>()

const revisions = ref<ArticleRevision[]>([])
const loading = ref(false)
const restoringId = ref<number | null>(null)
const detailVisible = ref(false)
const detail = ref<ArticleRevision | null>(null)

const detailTitle = computed(() =>
  detail.value ? `历史版本 v${detail.value.revisionNo}` : '历史版本'
)
const detailHtml = computed(() => sanitizeArticleContent(detail.value?.content || ''))

/* ---------- 与当前版本对比 ---------- */
const compareMode = ref(false)
const diffLoading = ref(false)
const diffError = ref('')
const diffLinesList = ref<DiffLine[]>([])

const diffGroups = computed(() => groupDiffLines(diffLinesList.value))
const diffStat = computed(() => diffStats(diffLinesList.value))

/** 超过该行数乘积不做 O(n×m) diff：真实长文（数千行）会在主线程分配数千万数字导致页面卡死 */
const MAX_DIFF_CELLS = 4_000_000

let loadSeq = 0
let detailSeq = 0
let compareSeq = 0

const toggleCompare = async () => {
  if (compareMode.value) {
    compareMode.value = false
    return
  }
  if (!props.articleId || !detail.value) return
  const seq = ++compareSeq
  diffLoading.value = true
  diffError.value = ''
  try {
    const response = await getArticle(Number(props.articleId))
    if (seq !== compareSeq) return
    const current = response?.data
    if (!current) {
      diffError.value = '无法加载当前版本（文章可能已被删除）'
      return
    }
    const oldLines = htmlToLines(detail.value.content || '')
    const newLines = htmlToLines(current.content || '')
    if (oldLines.length * newLines.length > MAX_DIFF_CELLS) {
      diffError.value = '正文过长，为避免页面卡顿暂不支持逐行对比（内容仍可在上方查看）'
      return
    }
    if (
      oldLines.join('\n') === newLines.join('\n') &&
      String(detail.value.content || '') !== String(current.content || '')
    ) {
      // 行级对比只看纯文本：仅调整图片、链接、样式等结构时文本相同，不能误报“内容一致”
      diffError.value = '纯文本内容一致，但 HTML 结构或样式有差异（逐行对比仅比较文本）'
      return
    }
    diffLinesList.value = diffLines(oldLines.join('\n'), newLines.join('\n'))
    compareMode.value = true
  } catch {
    if (seq === compareSeq) {
      diffError.value = '加载当前版本失败，请稍后重试'
    }
  } finally {
    if (seq === compareSeq) {
      diffLoading.value = false
    }
  }
}

async function load() {
  if (!props.articleId) {
    revisions.value = []
    return
  }
  const seq = ++loadSeq
  loading.value = true
  try {
    const response = await listArticleRevisions(Number(props.articleId))
    if (seq !== loadSeq) return
    revisions.value = response.data || []
  } catch {
    if (seq === loadSeq) {
      revisions.value = []
      ElMessage.error('加载修订历史失败，请稍后重试')
    }
  } finally {
    if (seq === loadSeq) {
      loading.value = false
    }
  }
}

async function openDetail(row: ArticleRevision) {
  const seq = ++detailSeq
  const activeArticleId = props.articleId
  compareMode.value = false
  diffError.value = ''
  compareSeq++
  try {
    const response = await getArticleRevision(row.id)
    if (seq !== detailSeq || props.articleId !== activeArticleId) return
    detail.value = response.data || null
    detailVisible.value = true
  } catch {
    if (seq === detailSeq) {
      ElMessage.error('加载历史版本失败，请稍后重试')
    }
  }
}

async function handleRestore(row: ArticleRevision) {
  try {
    await ElMessageBox.confirm(
      `恢复到版本 v${row.revisionNo}？当前内容会先保存为新版本，可再次恢复。` +
        '内容类型、发布状态、置顶、推荐和定时发布时间保持不变。',
      '恢复历史版本',
      { type: 'warning', confirmButtonText: '恢复', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  restoringId.value = row.id
  try {
    await restoreArticleRevision(row.id)
    ElMessage.success('已恢复历史版本')
    emit('restored')
    await load()
  } finally {
    restoringId.value = null
  }
}

watch(
  () => props.modelValue,
  open => {
    if (open) {
      detailVisible.value = false
      detail.value = null
      load()
    }
  },
  { immediate: true }
)

watch(
  () => props.articleId,
  () => {
    if (props.modelValue) load()
  }
)
</script>

<style scoped>
.rev-history {
  min-height: 200px;
}

.rev-scope-tip {
  margin: 0 0 12px;
  padding: 8px 10px;
  border-radius: var(--el-border-radius-base);
  background: var(--el-fill-color-light);
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.6;
}

.rev-list {
  list-style: none;
  margin: 0;
  padding: 0;
}

.rev-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 4px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.rev-item:last-child {
  border-bottom: none;
}

.rev-main {
  min-width: 0;
}

.rev-title {
  overflow: hidden;
  color: var(--el-text-color-primary);
  font-size: 14px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rev-meta {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.rev-actions {
  flex-shrink: 0;
}

.rev-detail-meta {
  margin: 0 0 8px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.rev-detail-title {
  margin: 0 0 8px;
  color: var(--el-text-color-primary);
  font-size: 18px;
}

.rev-detail-summary {
  margin: 0 0 16px;
  color: var(--el-text-color-regular);
  font-size: 13px;
}

.rev-compare-btn {
  margin-left: 12px;
}

.rev-diff-error {
  padding: 12px;
  color: var(--el-color-danger);
  background: var(--el-fill-color-light);
  border-radius: 6px;
}

.rev-diff-stats {
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);

  .stat-del {
    color: var(--el-color-danger);
    font-weight: 600;
  }

  .stat-add {
    color: var(--el-color-success);
    font-weight: 600;
  }
}

.rev-diff {
  max-height: 52vh;
  overflow: auto;
  font-family: var(--mo-font-mono, monospace);
  font-size: 12px;
  background: var(--el-fill-color-lighter);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
}

.diff-group {
  display: flex;
  gap: 6px;
  padding: 2px 8px;
}

.diff-del {
  background: color-mix(in srgb, var(--el-color-danger) 12%, transparent);
}

.diff-add {
  background: color-mix(in srgb, var(--el-color-success) 12%, transparent);
}

.diff-mark {
  flex: none;
  width: 14px;
  color: var(--el-text-color-secondary);
  font-weight: 600;
  user-select: none;
}

.diff-lines {
  min-width: 0;
  flex: 1;
  white-space: pre-wrap;
  word-break: break-word;
}

.diff-empty {
  padding: 16px;
  color: var(--el-text-color-secondary);
  text-align: center;
}

.rev-detail-content {
  overflow-wrap: anywhere;
  color: var(--el-text-color-primary);
  line-height: 1.75;
}

.rev-detail-content :deep(img) {
  max-width: 100%;
}
</style>
