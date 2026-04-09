<script setup lang="ts">
import { computed, ref } from 'vue'
import { VideoPlay, Document } from '@element-plus/icons-vue'
import type { AnnouncementAttachment } from '@/api/announcements'
import { attachmentResolvedUrl, isImageName, isVideoName, triggerFileDownload } from '@/utils/fileUrl'

const props = defineProps<{
  attachments: AnnouncementAttachment[] | null | undefined
}>()

const list = computed(() => (Array.isArray(props.attachments) ? props.attachments : []))

const previewVideoOpen = ref(false)
const previewVideoUrl = ref('')

function kindOf(a: AnnouncementAttachment): 'image' | 'video' | 'file' {
  if (isImageName(a.name)) return 'image'
  if (isVideoName(a.name)) return 'video'
  return 'file'
}

function openVideo(url: string) {
  previewVideoUrl.value = url
  previewVideoOpen.value = true
}

function download(a: AnnouncementAttachment) {
  const url = a.url || attachmentResolvedUrl(a)
  if (!url && !a.objectKey) return
  triggerFileDownload(url || '', a.name || undefined, a.objectKey)
}
</script>

<template>
  <div v-if="list.length" class="ann-att-view rounded-xl border border-slate-200 bg-white p-4 space-y-3">
    <div class="text-sm font-semibold text-[#0f172a] flex items-center gap-2">
      <span class="inline-flex h-7 w-7 rounded-lg bg-indigo-500/15 text-indigo-700 items-center justify-center">
        <Document class="h-4 w-4" />
      </span>
      附件（{{ list.length }}）
    </div>
    <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
      <div
        v-for="(a, i) in list"
        :key="`${a.objectKey}-${i}`"
        class="ann-att-card rounded-lg border border-slate-100 bg-slate-50/90 p-3 flex flex-col gap-2"
      >
        <div class="text-xs font-medium text-slate-800 line-clamp-2 break-all">{{ a.name || '未命名' }}</div>
        <template v-if="kindOf(a) === 'image'">
          <div class="ann-media-shell">
            <el-image
              :src="attachmentResolvedUrl(a)"
              fit="contain"
              class="ann-media-image"
              :preview-src-list="[attachmentResolvedUrl(a)]"
              preview-teleported
              hide-on-click-modal
              :preview-options="{ zIndex: 10050 }"
            />
          </div>
        </template>
        <template v-else-if="kindOf(a) === 'video'">
          <div class="ann-media-shell ann-video-shell">
            <video
              :src="attachmentResolvedUrl(a)"
              controls
              playsinline
              class="ann-media-video"
              preload="metadata"
            />
          </div>
          <el-button size="small" plain type="primary" :icon="VideoPlay" @click="openVideo(attachmentResolvedUrl(a))">
            大屏播放
          </el-button>
        </template>
        <template v-else>
          <div class="flex-1 flex items-center text-xs text-slate-500">
            此类型请下载或使用新窗口打开（浏览器可能在线预览 PDF 等）。
          </div>
          <el-button size="small" type="primary" link @click="download(a)">下载 / 打开</el-button>
        </template>
      </div>
    </div>

    <el-dialog
      v-model="previewVideoOpen"
      title="视频预览"
      width="min(920px, 96vw)"
      destroy-on-close
      align-center
      append-to-body
      class="ann-video-fullscreen-dialog"
    >
      <video
        v-if="previewVideoUrl"
        :src="previewVideoUrl"
        controls
        playsinline
        class="ann-video-dialog"
        autoplay
      />
    </el-dialog>
  </div>
</template>

<style scoped>
.ann-att-card {
  min-height: 0;
  overflow: visible;
}
.ann-media-shell {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 7rem;
  max-height: 14rem;
  overflow: hidden;
  background: #f1f5f9;
  border-radius: 8px;
}
.ann-video-shell {
  background: #0f172a;
}
.ann-media-image {
  width: 100%;
  max-height: 14rem;
}
.ann-media-image :deep(.el-image__inner) {
  object-fit: contain !important;
  max-height: 14rem;
}
.ann-media-video {
  width: 100%;
  max-height: 14rem;
  object-fit: contain;
  vertical-align: middle;
}
.ann-video-dialog {
  display: block;
  width: 100%;
  max-width: 100%;
  max-height: 85vh;
  object-fit: contain;
  margin: 0 auto;
  background: #000;
  border-radius: 8px;
}
</style>
