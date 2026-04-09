<script setup lang="ts">
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import type { UploadRequestOptions } from 'element-plus'
import { Paperclip, VideoPlay } from '@element-plus/icons-vue'
import * as filesApi from '@/api/files'
import type { AnnouncementAttachment } from '@/api/announcements'
import { attachmentResolvedUrl, isImageName, isVideoName } from '@/utils/fileUrl'

withDefaults(
  defineProps<{
    /** 是否禁用上传（查看态） */
    disabled?: boolean
  }>(),
  { disabled: false },
)

const model = defineModel<AnnouncementAttachment[]>({ default: () => [] })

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

async function customUpload(opt: UploadRequestOptions) {
  const raw = opt.file as File
  if (!raw) return
  try {
    const res = await filesApi.uploadFile(raw)
    model.value = [
      ...model.value,
      {
        name: raw.name || '未命名文件',
        objectKey: res.objectKey || '',
        url: res.url,
        hash: res.hash,
      },
    ]
    ElMessage.success(`已添加：${raw.name}`)
    opt.onSuccess?.(res)
  } catch (e: unknown) {
    ElMessage.error(e instanceof Error ? e.message : '上传失败')
    // eslint-disable-next-line @typescript-eslint/no-explicit-any
    opt.onError?.(e as any)
  }
}

function removeAt(i: number) {
  const next = [...model.value]
  next.splice(i, 1)
  model.value = next
}
</script>

<template>
  <div class="ann-att-editor flex w-full min-w-0 flex-col gap-3">
    <div v-if="!disabled" class="flex flex-col gap-2">
      <el-upload
        :show-file-list="false"
        :http-request="customUpload"
        :disabled="disabled"
        multiple
      >
        <el-button type="primary" plain :icon="Paperclip">添加附件（任意格式）</el-button>
      </el-upload>
      <span class="text-xs text-slate-500"
        >支持文档、压缩包、图片、视频等；图片与视频在公告页可直接预览。</span>
    </div>
    <el-table v-if="model.length" :data="model" size="small" border class="!rounded-lg overflow-hidden">
      <el-table-column prop="name" label="文件名" min-width="200" show-overflow-tooltip />
      <el-table-column label="objectKey" min-width="160" show-overflow-tooltip>
        <template #default="{ row }">
          <span class="text-xs font-mono text-slate-600">{{ row.objectKey }}</span>
        </template>
      </el-table-column>
      <el-table-column v-if="!disabled" label="操作" width="88" fixed="right">
        <template #default="{ $index }">
          <el-button link type="danger" size="small" @click="removeAt($index)">移除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <div
      v-if="model.length && model.some((a) => kindOf(a) === 'image' || kindOf(a) === 'video')"
      class="ann-att-editor-previews rounded-xl border border-slate-200 bg-slate-50/80 p-3"
    >
      <div class="mb-2 text-xs font-semibold text-slate-700">预览（图片可点击放大；视频可拖拽进度）</div>
      <div class="flex flex-wrap gap-3">
        <template v-for="(a, i) in model" :key="`${a.objectKey}-${i}`">
          <div
            v-if="kindOf(a) === 'image' || kindOf(a) === 'video'"
            class="flex w-[220px] flex-shrink-0 flex-col gap-2 rounded-lg border border-slate-200 bg-white p-2 sm:w-[260px]"
          >
            <div class="line-clamp-2 break-all text-xs text-slate-600">{{ a.name || '未命名' }}</div>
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
            <template v-else>
              <div class="ann-media-shell ann-video-shell">
                <video
                  :src="attachmentResolvedUrl(a)"
                  controls
                  playsinline
                  class="ann-media-video"
                  preload="metadata"
                />
              </div>
              <el-button
                size="small"
                plain
                type="primary"
                :icon="VideoPlay"
                @click="openVideo(attachmentResolvedUrl(a))"
              >
                大屏播放
              </el-button>
            </template>
          </div>
        </template>
      </div>
    </div>

    <el-dialog v-model="previewVideoOpen" title="视频预览" width="min(920px, 96vw)" destroy-on-close align-center>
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
.ann-media-shell {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 7rem;
  max-height: 14rem;
  overflow: hidden;
  background: #f8fafc;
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
