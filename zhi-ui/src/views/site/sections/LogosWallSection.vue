<template>
  <!-- 无友链数据时整块不渲染：企业官网展示「客户 A/B」这类占位名比留白更伤可信度 -->
  <section v-if="partnerNames.length" class="pad surface">
    <div class="eh-wrap">
      <div class="tpl-sec-head rv">
        <div class="sec-tag">客户与案例</div>
        <h2>{{ cfg.title || '他们已经在用' }}</h2>
      </div>
      <div class="logos rv">
        <div v-for="name in partnerNames" :key="name" class="logocell">{{ name }}</div>
      </div>
    </div>
  </section>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { getFrontFriendLinkList } from '@/api/site/friendLink'

/** config.count 控制 Logo 墙格数（默认 8）；数据来源为友链，无数据整块隐藏 */
const props = defineProps<{ config?: Record<string, any> }>()

const count = computed(() => Number(props.config?.count) || 8)
const cfg = computed(() => props.config ?? {})
const partnerNames = ref<string[]>([])

onMounted(async () => {
  try {
    const raw = await getFrontFriendLinkList()
    const list: unknown = Array.isArray(raw)
      ? raw
      : ((raw as { data?: unknown[]; rows?: unknown[] })?.data ??
        (raw as { data?: unknown[]; rows?: unknown[] })?.rows ??
        [])
    partnerNames.value = (Array.isArray(list) ? list : [])
      .map((item: unknown) => String((item as { name?: unknown })?.name ?? '').trim())
      .filter(Boolean)
      .slice(0, count.value)
  } catch {
    partnerNames.value = []
  }
})
</script>
