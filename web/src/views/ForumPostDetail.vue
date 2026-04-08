<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import { Document, Download, View, Star, StarFilled, Delete, Plus } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { uploadFile } from '@/api/files'
import * as forumApi from '@/api/forum'
import type { ForumPost, ForumComment, ForumPostAttachment } from '@/api/forum'
import { resolveFileUrl, isImageName, isPdfName, isVideoName } from '@/utils/fileUrl'
import { useAuthStore } from '@/stores/auth'
import LikeThumbIcon from '@/components/icons/LikeThumbIcon.vue'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const adminMode = computed(() => route.path.startsWith('/admin/'))
const basePath = computed(() => (adminMode.value ? '/admin' : '/employee'))
const postId = computed(() => Number(route.params.id))

const activePost = ref<ForumPost | null>(null)
const comments = ref<ForumComment[]>([])
const commentHtml = ref('')
const replyTarget = ref<ForumComment | null>(null)
const pageLoading = ref(true)
const commentLoading = ref(false)

const imagePreviewVisible = ref(false)
const imagePreviewUrls = ref<string[]>([])
const imagePreviewInitialIndex = ref(0)
const pdfPreviewVisible = ref(false)
const pdfPreviewUrl = ref('')
const pdfPreviewName = ref('')

const postEditOpen = ref(false)
const postForm = reactive({ title: '' })
const postHtml = ref('')
const postSaving = ref(false)
const postAttachments = ref<
  { hash: string; fileType: 'FILE' | 'VIDEO'; originalName: string; size: number }[]
>([])
const postFileInput = ref<HTMLInputElement | null>(null)

function isImageAtt(att: ForumPostAttachment) {
  return isImageName(att.originalName, att.contentType)
}
function isPdfAtt(att: ForumPostAttachment) {
  return isPdfName(att.originalName, att.contentType)
}
function isVideoAtt(att: ForumPostAttachment) {
  return isVideoName(att.originalName, att.contentType)
}
function attUrl(att: ForumPostAttachment) {
  return resolveFileUrl(att.url)
}

function inferFileType(file: File): 'FILE' | 'VIDEO' {
  if (file.type.startsWith('video/')) return 'VIDEO'
  const n = file.name.toLowerCase()
  if (/\.(mp4|webm|ogg|mov|mkv|avi|m4v)$/.test(n)) return 'VIDEO'
  return 'FILE'
}

const canEditPost = computed(() => {
  const p = activePost.value
  if (!p) return false
  if (adminMode.value) return true
  return auth.user?.id != null && p.userId === auth.user.id
})

function goBack() {
  void router.push(`${basePath.value}/forum`)
}

function openImagePreview(atts: ForumPostAttachment[], initialAtt: ForumPostAttachment) {
  const images = atts.filter(isImageAtt)
  if (!images.length) return
  imagePreviewUrls.value = images.map((a) => attUrl(a))
  imagePreviewInitialIndex.value = Math.max(0, images.findIndex((a) => a.id === initialAtt.id))
  imagePreviewVisible.value = true
}

function openPdfPreview(att: ForumPostAttachment) {
  pdfPreviewUrl.value = attUrl(att)
  pdfPreviewName.value = att.originalName || 'PDF 预览'
  pdfPreviewVisible.value = true
}

async function loadAll() {
  const id = postId.value
  if (!Number.isFinite(id) || id <= 0) {
    ElMessage.warning('无效的帖子')
    goBack()
    return
  }
  pageLoading.value = true
  try {
    const p = await forumApi.getPost(id)
    activePost.value = p
    comments.value = await forumApi.listComments(id)
  } catch {
    activePost.value = null
    ElMessage.warning('帖子不存在')
    goBack()
  } finally {
    pageLoading.value = false
  }
}

onMounted(() => void loadAll())
watch(postId, () => void loadAll())

function commentLabel(c: ForumComment) {
  return `#${c.userId ?? '—'} · ${c.createdAt ?? ''}`
}

function startReply(c: ForumComment) {
  replyTarget.value = c
}

async function submitComment() {
  const html = commentHtml.value
  if (!activePost.value || !html || html.trim() === '' || html === '<p><br></p>') return
  commentLoading.value = true
  try {
    const c = await forumApi.addComment(activePost.value.id, {
      content: html,
      parentId: replyTarget.value?.id ?? undefined,
    })
    comments.value.push(c)
    commentHtml.value = ''
    replyTarget.value = null
    ElMessage.success('已发送')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '失败')
  } finally {
    commentLoading.value = false
  }
}

async function onLike() {
  const row = activePost.value
  if (!row) return
  try {
    if (row.liked) {
      const res = await forumApi.unlikePost(row.id)
      row.liked = false
      row.likes = res.likes
    } else {
      const res = await forumApi.likePost(row.id)
      row.liked = true
      row.likes = res.likes
    }
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function onFavorite() {
  const row = activePost.value
  if (!row) return
  try {
    if (row.favorited) {
      const res = await forumApi.unfavoritePost(row.id)
      row.favorited = false
      row.favorites = res.favorites
    } else {
      const res = await forumApi.favoritePost(row.id)
      row.favorited = true
      row.favorites = res.favorites
    }
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

function openEditPost() {
  if (!activePost.value) return
  postForm.title = activePost.value.title
  postHtml.value = activePost.value.content || ''
  postAttachments.value = (activePost.value.postAttachments || [])
    .filter((f) => f.fileHash)
    .map((f) => ({
      hash: f.fileHash as string,
      fileType: (f.fileType === 'VIDEO' ? 'VIDEO' : 'FILE') as 'FILE' | 'VIDEO',
      originalName: f.originalName || '',
      size: f.fileSize || 0,
    }))
  postEditOpen.value = true
}

function triggerPostFilePick() {
  postFileInput.value?.click()
}

function onPostFilePick(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  void (async () => {
    try {
      const up = await uploadFile(file)
      if (!up.hash) throw new Error('上传未返回 hash')
      postAttachments.value.push({
        hash: up.hash,
        fileType: inferFileType(file),
        originalName: file.name,
        size: file.size,
      })
    } catch (err) {
      ElMessage.error(err instanceof Error ? err.message : '上传失败')
    }
  })()
}

function removePostAttach(i: number) {
  postAttachments.value.splice(i, 1)
}

async function savePost() {
  if (!activePost.value) return
  postSaving.value = true
  try {
    const updated = await forumApi.updatePost(activePost.value.id, {
      title: postForm.title,
      content: postHtml.value,
      attachments: postAttachments.value,
    })
    activePost.value = updated
    postEditOpen.value = false
    ElMessage.success('已保存')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '失败')
  } finally {
    postSaving.value = false
  }
}

async function deleteCurrentPost() {
  if (!activePost.value) return
  try {
    await ElMessageBox.confirm('确定删除该帖及评论？', '确认', { type: 'warning' })
    await forumApi.deletePost(activePost.value.id)
    ElMessage.success('已删除')
    goBack()
  } catch {
    /* cancel */
  }
}

async function adminDeleteComment(c: ForumComment) {
  if (!activePost.value || !adminMode.value) return
  try {
    await ElMessageBox.confirm('删除该评论？', '确认', { type: 'warning' })
    await forumApi.adminDeleteComment(activePost.value.id, c.id)
    comments.value = comments.value.filter((x) => x.id !== c.id)
    ElMessage.success('已删除')
  } catch {
    /* cancel */
  }
}
</script>

<template>
  <div v-loading="pageLoading" class="wh-card p-6 min-h-[60vh]">
    <template v-if="activePost">
      <div class="mb-4">
        <el-button text type="primary" class="!px-0 mb-2" @click="goBack">← 返回论坛</el-button>
        <div class="flex flex-wrap items-start justify-between gap-3">
          <div class="min-w-0 flex-1">
            <h1 class="text-xl font-semibold text-[#0f172a] m-0 break-words">{{ activePost.title }}</h1>
            <div class="mt-2 flex flex-wrap items-center gap-2 text-sm">
              <span class="text-slate-500">作者</span>
              <span
                v-if="auth.user?.id != null && activePost.userId === auth.user.id"
                class="inline-flex items-center rounded px-2 py-0.5 text-xs font-medium bg-emerald-500 text-white"
              >
                自己
              </span>
              <span v-else class="text-slate-700">{{ activePost.authorName || `用户${activePost.userId ?? '—'}` }}</span>
              <span class="text-slate-400">·</span>
              <span class="text-slate-500">{{ activePost.createdAt }}</span>
            </div>
          </div>
        </div>
      </div>

      <div class="flex flex-wrap gap-2 mb-4">
        <el-button v-if="canEditPost" size="small" type="primary" @click="openEditPost">编辑帖子</el-button>
        <el-button v-if="canEditPost" size="small" type="danger" @click="deleteCurrentPost">删除帖子</el-button>
        <el-button size="small" :type="activePost.liked ? 'primary' : 'default'" @click="onLike">
          <span class="inline-flex items-center gap-1">
            <LikeThumbIcon class="text-base" :class="activePost.liked ? 'text-white' : 'text-blue-500'" />
            {{ activePost.liked ? '已赞' : '点赞' }} {{ activePost.likes ?? 0 }}
          </span>
        </el-button>
        <el-button size="small" :type="activePost.favorited ? 'warning' : 'default'" @click="onFavorite">
          <el-icon class="mr-1"><StarFilled v-if="activePost.favorited" /><Star v-else /></el-icon>
          {{ activePost.favorited ? '已收藏' : '收藏' }} {{ activePost.favorites ?? 0 }}
        </el-button>
      </div>

      <div class="wh-rich-html border border-slate-100 rounded-lg p-3 bg-slate-50/50 text-sm text-slate-800 mb-4">
        <div class="ql-snow ql-editor border-0 p-0" v-html="activePost.content" />
      </div>

      <template v-if="(activePost.postAttachments || []).length">
        <el-divider content-position="left">附件</el-divider>
        <div class="grid grid-cols-1 sm:grid-cols-2 gap-3 mb-4">
          <div
            v-for="att in activePost.postAttachments"
            :key="att.id ?? att.fileHash"
            class="rounded-lg border border-slate-200 bg-white p-3"
          >
            <div v-if="isImageAtt(att)" class="space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-sm text-slate-600 truncate">{{ att.originalName || '图片' }}</span>
                <div class="flex gap-1">
                  <el-button link type="primary" size="small" @click="openImagePreview(activePost.postAttachments!, att)">
                    <el-icon><View /></el-icon>预览
                  </el-button>
                  <el-button link type="primary" size="small" :href="attUrl(att)" target="_blank">
                    <el-icon><Download /></el-icon>下载
                  </el-button>
                </div>
              </div>
              <el-image
                :src="attUrl(att)"
                :preview-src-list="[attUrl(att)]"
                fit="contain"
                class="w-full h-40 rounded border cursor-pointer"
                @click="openImagePreview(activePost.postAttachments!, att)"
              />
            </div>
            <div v-else-if="isPdfAtt(att)" class="space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-sm text-slate-600 truncate">{{ att.originalName || 'PDF' }}</span>
                <div class="flex gap-1">
                  <el-button link type="primary" size="small" @click="openPdfPreview(att)">
                    <el-icon><View /></el-icon>预览
                  </el-button>
                  <el-button link type="primary" size="small" :href="attUrl(att)" target="_blank">
                    <el-icon><Download /></el-icon>下载
                  </el-button>
                </div>
              </div>
            </div>
            <div v-else-if="isVideoAtt(att)" class="space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-sm text-slate-600 truncate">{{ att.originalName || '视频' }}</span>
                <el-button link type="primary" size="small" :href="attUrl(att)" target="_blank">
                  <el-icon><Download /></el-icon>下载
                </el-button>
              </div>
              <video class="w-full h-40 rounded border" controls preload="metadata" :src="attUrl(att)" />
            </div>
            <div v-else class="flex items-center justify-between py-2">
              <div class="flex items-center gap-2 min-w-0">
                <el-icon class="shrink-0 text-slate-500"><Document /></el-icon>
                <span class="text-sm text-slate-600 truncate">{{ att.originalName || att.fileHash || '附件' }}</span>
              </div>
              <a
                :href="attUrl(att)"
                target="_blank"
                rel="noopener noreferrer"
                class="inline-flex items-center gap-1 text-primary shrink-0 text-sm"
              >
                <el-icon><Download /></el-icon>下载
              </a>
            </div>
          </div>
        </div>
      </template>

      <el-divider content-position="left">评论</el-divider>
      <el-skeleton v-if="commentLoading" :rows="3" animated />
      <div v-else class="space-y-3 max-h-96 overflow-auto mb-4">
        <div
          v-for="c in comments"
          :key="c.id"
          class="rounded-lg border border-slate-100 bg-white p-2 text-sm"
          :style="c.parentId ? { marginLeft: '16px', borderLeft: '3px solid #3b82f6' } : {}"
        >
          <div class="text-xs text-slate-400 mb-1 flex flex-wrap justify-between gap-2">
            <span>{{ commentLabel(c) }}{{ c.parentId ? ' · 追评' : '' }}</span>
            <span>
              <el-button v-if="!adminMode" link type="primary" size="small" @click="startReply(c)">回复</el-button>
              <el-button v-if="adminMode" link type="danger" size="small" @click="adminDeleteComment(c)">删</el-button>
            </span>
          </div>
          <div class="wh-rich-html ql-snow ql-editor border-0 p-0 text-slate-800" v-html="c.content" />
        </div>
      </div>
      <div v-if="replyTarget" class="text-xs text-slate-500 mb-2">
        回复 #{{ replyTarget.id }}
        <el-button link type="primary" @click="replyTarget = null">取消</el-button>
      </div>
      <div v-if="!adminMode" class="forum-quillary rounded-lg border border-slate-200 mb-2">
        <QuillEditor v-model:content="commentHtml" content-type="html" theme="snow" class="wh-quill min-h-[140px]" />
      </div>
      <el-button v-if="!adminMode" type="primary" :loading="commentLoading" @click="submitComment">发送</el-button>
    </template>

    <el-dialog v-model="postEditOpen" :title="adminMode ? '编辑帖子' : '编辑我的帖子'" width="720px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="标题">
          <el-input v-model="postForm.title" />
        </el-form-item>
        <el-form-item label="正文">
          <div class="forum-quillary rounded-lg border border-slate-200">
            <QuillEditor v-model:content="postHtml" content-type="html" theme="snow" class="wh-quill min-h-[200px]" />
          </div>
        </el-form-item>
        <el-form-item>
          <template #label>
            <div class="flex items-center gap-2">
              <span>附件</span>
              <span class="text-xs text-slate-400">上传后自动识别类型；支持图片、PDF、视频预览</span>
            </div>
          </template>
          <el-button size="small" @click="triggerPostFilePick">
            <el-icon class="mr-1"><Plus /></el-icon>选择文件上传
          </el-button>
          <input ref="postFileInput" type="file" style="display: none" @change="onPostFilePick" />
          <div v-if="postAttachments.length" class="grid grid-cols-1 sm:grid-cols-2 gap-3 mt-3">
            <div
              v-for="(a, i) in postAttachments"
              :key="a.hash + '-' + i"
              class="rounded-lg border border-slate-200 bg-white p-3"
            >
              <div class="flex items-center justify-between">
                <div class="flex items-center gap-2 min-w-0">
                  <el-icon class="shrink-0 text-slate-500"><Document /></el-icon>
                  <span class="text-sm text-slate-600 truncate">{{ a.originalName }}</span>
                  <el-tag size="small">{{ a.fileType }}</el-tag>
                </div>
                <el-button link type="danger" size="small" @click="removePostAttach(i)">
                  <el-icon><Delete /></el-icon>移除
                </el-button>
              </div>
            </div>
          </div>
          <div v-else class="text-sm text-slate-400 py-2">暂无附件，可上传追加</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="postEditOpen = false">取消</el-button>
        <el-button type="primary" :loading="postSaving" @click="savePost">保存</el-button>
      </template>
    </el-dialog>

    <el-image-viewer
      v-if="imagePreviewVisible"
      :url-list="imagePreviewUrls"
      :initial-index="imagePreviewInitialIndex"
      teleported
      @close="imagePreviewVisible = false"
    />
    <el-dialog v-model="pdfPreviewVisible" :title="pdfPreviewName" width="900px" destroy-on-close @closed="pdfPreviewUrl = ''">
      <iframe v-if="pdfPreviewUrl" class="w-full h-[75vh] rounded-lg border" :src="pdfPreviewUrl" />
    </el-dialog>
  </div>
</template>

<style scoped>
.wh-rich-html :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: 8px;
}
.forum-quillary :deep(.ql-toolbar.ql-snow),
.forum-quillary :deep(.ql-container.ql-snow) {
  display: block !important;
  width: 100% !important;
  box-sizing: border-box;
}
</style>
