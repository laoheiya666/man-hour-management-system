<script setup lang="ts">
import type { NegotiationThreadItem } from '@/api/workHourAdjustments'
import { resolveFileUrl } from '@/utils/fileUrl'

defineProps<{
  items: NegotiationThreadItem[]
}>()

function fmtAt(at?: string | null) {
  if (!at) return '—'
  return String(at).replace('T', ' ').slice(0, 19)
}

function avatarSrc(u?: string | null) {
  const s = u?.trim()
  return s ? resolveFileUrl(s) || undefined : undefined
}
</script>

<template>
  <div class="negotiation-thread space-y-3">
    <div
      v-for="(item, idx) in items"
      :key="idx"
      class="flex gap-3 rounded-lg border border-slate-100 bg-slate-50/60 p-3"
    >
      <el-avatar :size="40" :src="avatarSrc(item.userAvatar)" class="shrink-0 !bg-slate-200">
        {{ (item.userName || '?').slice(0, 1) }}
      </el-avatar>
      <div class="min-w-0 flex-1">
        <div class="flex flex-wrap items-center gap-x-2 gap-y-1">
          <span class="font-medium text-slate-800 text-sm">{{ item.userName || '用户' }}</span>
          <el-tag v-if="item.label" size="small" type="info" effect="plain">{{ item.label }}</el-tag>
          <span class="text-xs text-slate-400">{{ fmtAt(item.at) }}</span>
        </div>
        <p v-if="item.plain" class="text-sm text-slate-600 mt-1.5 whitespace-pre-wrap">{{ item.plain }}</p>
        <div
          v-if="item.html"
          class="thread-html mt-2 text-sm border border-slate-100 rounded-md p-2 bg-white prose prose-sm max-w-none"
          v-html="item.html"
        />
      </div>
    </div>
  </div>
</template>

<style scoped>
.thread-html :deep(img) {
  max-width: 100%;
  height: auto;
}
</style>
