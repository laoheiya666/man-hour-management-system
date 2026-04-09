<script setup lang="ts">
import { ref } from 'vue'
import { VideoPlay } from '@element-plus/icons-vue'
import type { AdjustmentAttachment } from '@/api/workHourAdjustments'
import { attachmentResolvedUrl, buildFileServeUrl, isImageName, isVideoName } from '@/utils/fileUrl'

withDefaults(
  defineProps<{
    attachments: AdjustmentAttachment[]
    /** 详情等只读场景不显示移除 */
    showRemove?: boolean
  }>(),
  { showRemove: true },
)

const emit = defineEmits<{
  remove: [index: number]
}>()

const previewVideoOpen = ref(false)
const previewVideoUrl = ref('')

function resolved(f: AdjustmentAttachment): string {
  return attachmentResolvedUrl({ url: f.url, objectKey: f.objectKey })
}

/** 新开页/另存为时使用原始文件名（不强制 attachment，便于浏览器内预览 PDF 等） */
function openWithOriginalName(f: AdjustmentAttachment): string {
  return buildFileServeUrl(f.url, f.objectKey ?? null, f.originalName ?? null, 'inline')
}

function kindOf(f: AdjustmentAttachment): 'image' | 'video' | 'file' {
  if (isImageName(f.originalName)) return 'image'
  if (isVideoName(f.originalName)) return 'video'
  return 'file'
}

function openVideo(url: string) {
  previewVideoUrl.value = url
  previewVideoOpen.value = true
}
</script>

<template>
  <div v-if="attachments.length" class="negotiation-att-panel w-full min-w-0 space-y-3">
    <ul class="m-0 flex list-none flex-wrap gap-x-5 gap-y-2 p-0 text-sm text-indigo-700">
      <li
        v-for="(f, i) in attachments"
        :key="'l-' + i"
        class="inline-flex max-w-full flex-wrap items-center gap-2"
      >
        <a :href="openWithOriginalName(f)" target="_blank" rel="noopener" class="break-all underline">{{
          f.originalName || '附件'
        }}</a>
        <el-button v-if="showRemove" type="danger" link size="small" @click="emit('remove', i)">
          移除
        </el-button>
      </li>
    </ul>

    <div
      v-if="attachments.some((f) => kindOf(f) === 'image' || kindOf(f) === 'video')"
      class="rounded-lg border border-slate-200 bg-slate-50/90 p-3"
    >
      <div class="mb-2 text-xs font-semibold text-slate-600">
        预览（图片可点击放大；视频可拖拽进度）
      </div>
      <div class="flex flex-wrap gap-3">
        <template v-for="(f, i) in attachments" :key="'p-' + i">
          <div
            v-if="kindOf(f) === 'image' || kindOf(f) === 'video'"
            class="w-[220px] flex-shrink-0 rounded-md border border-slate-200 bg-white p-2 sm:w-[260px]"
          >
            <div class="break-all text-xs text-slate-600">{{ f.originalName || '附件' }}</div>
            <template v-if="kindOf(f) === 'image'">
              <div class="negotiation-media-shell mt-2">
                <el-image
                  :src="resolved(f)"
                  fit="contain"
                  class="negotiation-media-image"
                  :preview-src-list="[resolved(f)]"
                  preview-teleported
                  hide-on-click-modal
                  :preview-options="{ zIndex: 10050 }"
                />
              </div>
            </template>
            <template v-else>
              <div class="negotiation-media-shell negotiation-video-shell mt-2">
                <video :src="resolved(f)" controls playsinline class="negotiation-media-video" preload="metadata" />
              </div>
              <el-button
                size="small"
                plain
                type="primary"
                class="!mt-2"
                :icon="VideoPlay"
                @click="openVideo(resolved(f))"
              >
                大屏播放
              </el-button>
            </template>
          </div>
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
    >
      <video
        v-if="previewVideoUrl"
        :src="previewVideoUrl"
        controls
        playsinline
        class="negotiation-video-dialog"
        autoplay
      />
    </el-dialog>
  </div>
</template>

<style scoped>
.negotiation-media-shell {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 6rem;
  max-height: 14rem;
  overflow: hidden;
  background: #f1f5f9;
  border-radius: 8px;
}
.negotiation-video-shell {
  background: #0f172a;
}
.negotiation-media-image {
  width: 100%;
  max-height: 14rem;
}
.negotiation-media-image :deep(.el-image__inner) {
  object-fit: contain !important;
  max-height: 14rem;
}
.negotiation-media-video {
  width: 100%;
  max-height: 14rem;
  object-fit: contain;
  vertical-align: middle;
}
.negotiation-video-dialog {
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
