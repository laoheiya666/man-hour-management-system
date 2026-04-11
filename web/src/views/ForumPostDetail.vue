<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import { Document, Download, View, Star, StarFilled, Delete, Plus, VideoPlay } from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { uploadFile } from '@/api/files'
import * as forumApi from '@/api/forum'
import type { ForumPost, ForumComment, ForumPostAttachment } from '@/api/forum'
import {
  resolveFileUrl,
  isImageName,
  isPdfName,
  isVideoName,
  buildFileServeUrl,
  attachmentResolvedUrl,
} from '@/utils/fileUrl'
import { useAuthStore } from '@/stores/auth'
import LikeThumbIcon from '@/components/icons/LikeThumbIcon.vue'
import PreviewAvatar from '@/components/common/PreviewAvatar.vue'
import { isElMessageBoxCancel } from '@/utils/elMessageBox'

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
const commentSubmitting = ref(false)

/** 追评默认展示条数；超出则折叠 */
const COLLAPSED_PREVIEW = 3
const REPLY_PAGE_SIZE = 10
const expandedRoots = ref<Record<number, boolean>>({})
const replyPageByRoot = ref<Record<number, number>>({})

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
/** 编辑弹窗附件：须带 url/objectKey 供预览；上传中可仅有 localPreviewUrl */
type PostDraftAttachment = {
  hash: string
  fileType: 'FILE' | 'VIDEO'
  originalName: string
  size: number
  url?: string
  objectKey?: string
  uploading?: boolean
  localPreviewUrl?: string
}

const postAttachments = ref<PostDraftAttachment[]>([])
const postEditVideoPreviewOpen = ref(false)
const postEditVideoPreviewUrl = ref('')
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

/** 下载：带原始文件名（后端 Content-Disposition / dl=1） */
function attDownloadHref(att: ForumPostAttachment) {
  return buildFileServeUrl(att.url, att.objectKey ?? null, att.originalName ?? null, 'attachment')
}

function inferFileType(file: File): 'FILE' | 'VIDEO' {
  if (file.type.startsWith('video/')) return 'VIDEO'
  const n = file.name.toLowerCase()
  if (/\.(mp4|webm|ogg|mov|mkv|avi|m4v)$/.test(n)) return 'VIDEO'
  return 'FILE'
}

const commentPlaceholdersPool = ref<string[]>([])
const commentPlaceholder = ref('发条友善的评论吧～')
const commentQuillRef = ref<{
  setHTML: (html: string) => void
} | null>(null)

function pickRandomCommentPlaceholder() {
  const p = commentPlaceholdersPool.value
  if (!p.length) return
  if (p.length === 1) {
    commentPlaceholder.value = p[0]!
    return
  }
  let next = p[Math.floor(Math.random() * p.length)]!
  let guard = 0
  while (next === commentPlaceholder.value && guard++ < 8) {
    next = p[Math.floor(Math.random() * p.length)]!
  }
  commentPlaceholder.value = next
}

async function loadCommentPlaceholders() {
  try {
    const list = await forumApi.listCommentPlaceholders()
    if (list?.length) {
      commentPlaceholdersPool.value = list
      pickRandomCommentPlaceholder()
    }
  } catch {
    /* 使用默认 commentPlaceholder */
  }
}

/** 编辑/删帖：仅发帖人本人；管理端论坛路由下管理员可处理任意帖 */
const canEditPost = computed(() => {
  const p = activePost.value
  if (!p) return false
  if (adminMode.value && isAdmin.value) return true
  return auth.user?.id != null && p.userId === auth.user.id
})

const isAdmin = computed(() => auth.user?.role === 'ADMIN')

const commentByIdMap = computed(() => new Map(comments.value.map((c) => [c.id, c])))

type CommentThread = { root: ForumComment; floor: number; replies: ForumComment[] }

const commentThreads = computed((): CommentThread[] => {
  const list = comments.value
  const byId = new Map(list.map((c) => [c.id, c]))
  function rootIdOf(c: ForumComment): number {
    let cur: ForumComment | undefined = c
    while (cur?.parentId != null) {
      const p = byId.get(cur.parentId)
      if (!p) break
      cur = p
    }
    return cur!.id
  }
  const byRoot = new Map<number, ForumComment[]>()
  for (const c of list) {
    const rid = c.parentId == null ? c.id : rootIdOf(c)
    if (!byRoot.has(rid)) byRoot.set(rid, [])
    byRoot.get(rid)!.push(c)
  }
  const roots = list.filter((c) => c.parentId == null).sort((a, b) => a.id - b.id)
  return roots.map((root, i) => ({
    root,
    floor: i + 1,
    replies: (byRoot.get(root.id) ?? [])
      .filter((r) => r.id !== root.id)
      .sort((a, b) => a.id - b.id),
  }))
})

function formatCommentTime(iso?: string | null) {
  if (!iso) return '—'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return iso
  const pad = (n: number) => (n < 10 ? `0${n}` : `${n}`)
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

function replyParentLabel(c: ForumComment): string {
  if (c.parentId == null) return ''
  const p = commentByIdMap.value.get(c.parentId)
  if (!p) return ''
  return p.authorName || `用户${p.userId ?? '—'}`
}

function isThreadExpanded(rootId: number) {
  return !!expandedRoots.value[rootId]
}

function expandThread(rootId: number) {
  expandedRoots.value = { ...expandedRoots.value, [rootId]: true }
  replyPageByRoot.value = { ...replyPageByRoot.value, [rootId]: 1 }
}

function collapseThread(rootId: number) {
  const next = { ...expandedRoots.value }
  delete next[rootId]
  expandedRoots.value = next
  const rp = { ...replyPageByRoot.value }
  delete rp[rootId]
  replyPageByRoot.value = rp
}

function setReplyPage(rootId: number, page: number) {
  replyPageByRoot.value = { ...replyPageByRoot.value, [rootId]: page }
}

function visibleReplies(thread: CommentThread): ForumComment[] {
  const all = thread.replies
  const n = all.length
  if (n === 0) return []
  const exp = isThreadExpanded(thread.root.id)
  if (!exp) {
    return n <= COLLAPSED_PREVIEW ? all : all.slice(0, COLLAPSED_PREVIEW)
  }
  if (n <= REPLY_PAGE_SIZE) {
    return all
  }
  const page = replyPageByRoot.value[thread.root.id] ?? 1
  const start = (page - 1) * REPLY_PAGE_SIZE
  return all.slice(start, start + REPLY_PAGE_SIZE)
}

/** 删评：本人评论、帖主可删本帖下任意评；管理端论坛管理员可删任意评（不可改评，仅后端支持改） */
function canDeleteComment(c: ForumComment) {
  if (adminMode.value && isAdmin.value) return true
  if (auth.user?.id == null) return false
  if (c.userId === auth.user.id) return true
  const p = activePost.value
  return !!(p && p.userId === auth.user.id)
}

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

onMounted(() => {
  void loadAll()
  void loadCommentPlaceholders()
  forumDetailPoll = setInterval(() => {
    if (document.hidden || !activePost.value) return
    void reloadComments()
    void refreshPostSilently()
  }, 8000)
  document.addEventListener('visibilitychange', onForumDetailVisibility)
})
watch(postId, () => void loadAll())

onUnmounted(() => {
  if (forumDetailPoll != null) {
    clearInterval(forumDetailPoll)
    forumDetailPoll = null
  }
  document.removeEventListener('visibilitychange', onForumDetailVisibility)
})

function startReply(c: ForumComment) {
  replyTarget.value = c
}

async function reloadComments() {
  if (!activePost.value) return
  comments.value = await forumApi.listComments(activePost.value.id)
}

async function refreshPostSilently() {
  const id = postId.value
  if (!Number.isFinite(id) || id <= 0 || !activePost.value) return
  try {
    const p = await forumApi.getPost(id)
    if (activePost.value && p.id === activePost.value.id) {
      activePost.value = p
    }
  } catch {
    /* 轮询失败忽略 */
  }
}

let forumDetailPoll: ReturnType<typeof setInterval> | null = null

function onForumDetailVisibility() {
  if (!document.hidden && activePost.value) {
    void reloadComments()
    void refreshPostSilently()
  }
}

async function submitComment() {
  const html = commentHtml.value
  if (!activePost.value || !html || html.trim() === '' || html === '<p><br></p>') return
  commentSubmitting.value = true
  try {
    await forumApi.addComment(activePost.value.id, {
      content: html,
      parentId: replyTarget.value?.id ?? undefined,
    })
    await reloadComments()
    replyTarget.value = null
    commentHtml.value = ''
    await nextTick()
    commentQuillRef.value?.setHTML('')
    pickRandomCommentPlaceholder()
    ElMessage.success('已发送')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '失败')
  } finally {
    commentSubmitting.value = false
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
      url: f.url,
      objectKey: f.objectKey,
    }))
  postEditOpen.value = true
}

function triggerPostFilePick() {
  postFileInput.value?.click()
}

function draftPreviewUrl(a: PostDraftAttachment): string {
  if (a.localPreviewUrl) return a.localPreviewUrl
  return attachmentResolvedUrl({ url: a.url, objectKey: a.objectKey })
}

function openPostEditVideo(url: string) {
  postEditVideoPreviewUrl.value = url
  postEditVideoPreviewOpen.value = true
}

function onPostFilePick(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  const localPreviewUrl = URL.createObjectURL(file)
  const row: PostDraftAttachment = {
    hash: '',
    fileType: inferFileType(file),
    originalName: file.name,
    size: file.size,
    uploading: true,
    localPreviewUrl,
  }
  postAttachments.value.push(row)
  const idx = postAttachments.value.length - 1
  void (async () => {
    try {
      const up = await uploadFile(file)
      if (!up.hash) throw new Error('上传未返回 hash')
      const cur = postAttachments.value[idx]
      if (cur) {
        cur.hash = up.hash
        cur.url = up.url
        cur.objectKey = up.objectKey
        cur.uploading = false
        if (cur.localPreviewUrl) {
          URL.revokeObjectURL(cur.localPreviewUrl)
          cur.localPreviewUrl = undefined
        }
      }
    } catch (err) {
      postAttachments.value.splice(idx, 1)
      URL.revokeObjectURL(localPreviewUrl)
      ElMessage.error(err instanceof Error ? err.message : '上传失败')
    }
  })()
}

function removePostAttach(i: number) {
  const a = postAttachments.value[i]
  if (a?.localPreviewUrl) URL.revokeObjectURL(a.localPreviewUrl)
  postAttachments.value.splice(i, 1)
}

async function savePost() {
  if (!activePost.value) return
  postSaving.value = true
  try {
    const updated = await forumApi.updatePost(activePost.value.id, {
      title: postForm.title,
      content: postHtml.value,
      attachments: postAttachments.value
        .filter((a) => a.hash && !a.uploading)
        .map(({ hash, fileType, originalName, size }) => ({ hash, fileType, originalName, size })),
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
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '删除失败')
  }
}

async function removeComment(c: ForumComment) {
  if (!activePost.value) return
  try {
    await ElMessageBox.confirm('确定删除该条评论及其所有追评？', '确认', { type: 'warning' })
    await forumApi.deleteComment(activePost.value.id, c.id)
    await reloadComments()
    ElMessage.success('已删除')
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '删除失败')
  }
}

/** 帖子正文 / 评论 / 评论框内图片：点击用大图预览（同一块编辑器内多图可左右切换） */
function onRichAreaImageClick(ev: MouseEvent) {
  const t = ev.target
  if (!(t instanceof HTMLImageElement)) return
  ev.preventDefault()
  const src = t.currentSrc || t.src
  if (!src) return
  const editorRoot = t.closest<HTMLElement>('.ql-editor') || t.closest<HTMLElement>('.wh-rich-html')
  const imgs = editorRoot?.querySelectorAll<HTMLImageElement>('img') ?? [t]
  const urls = [...new Set(Array.from(imgs).map((i) => i.currentSrc || i.src).filter(Boolean))]
  const idx = urls.indexOf(src)
  imagePreviewUrls.value = urls.length ? urls : [src]
  imagePreviewInitialIndex.value = idx >= 0 ? idx : 0
  imagePreviewVisible.value = true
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
            <LikeThumbIcon class="text-base" :class="activePost.liked ? 'text-white' : 'text-rose-500'" />
            {{ activePost.liked ? '已赞' : '点赞' }} {{ activePost.likes ?? 0 }}
          </span>
        </el-button>
        <el-button size="small" :type="activePost.favorited ? 'warning' : 'default'" @click="onFavorite">
          <el-icon class="mr-1"><StarFilled v-if="activePost.favorited" /><Star v-else /></el-icon>
          {{ activePost.favorited ? '已收藏' : '收藏' }} {{ activePost.favorites ?? 0 }}
        </el-button>
      </div>

      <div
        class="wh-rich-html border border-slate-100 rounded-lg p-3 bg-slate-50/50 text-sm text-slate-800 mb-4 forum-rte-image-host"
        @click="onRichAreaImageClick"
      >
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
                  <el-button
                    link
                    type="primary"
                    size="small"
                    @click.stop="openImagePreview(activePost.postAttachments!, att)"
                  >
                    <el-icon><View /></el-icon>预览
                  </el-button>
                  <el-button link type="primary" size="small" :href="attDownloadHref(att)" target="_blank">
                    <el-icon><Download /></el-icon>下载
                  </el-button>
                </div>
              </div>
              <el-image
                :src="attUrl(att)"
                fit="contain"
                preview-disabled
                class="w-full h-40 rounded border cursor-pointer"
                @click.stop="openImagePreview(activePost.postAttachments!, att)"
              />
            </div>
            <div v-else-if="isPdfAtt(att)" class="space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-sm text-slate-600 truncate">{{ att.originalName || 'PDF' }}</span>
                <div class="flex gap-1">
                  <el-button link type="primary" size="small" @click="openPdfPreview(att)">
                    <el-icon><View /></el-icon>预览
                  </el-button>
                  <el-button link type="primary" size="small" :href="attDownloadHref(att)" target="_blank">
                    <el-icon><Download /></el-icon>下载
                  </el-button>
                </div>
              </div>
            </div>
            <div v-else-if="isVideoAtt(att)" class="space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-sm text-slate-600 truncate">{{ att.originalName || '视频' }}</span>
                <el-button link type="primary" size="small" :href="attDownloadHref(att)" target="_blank">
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
                :href="attDownloadHref(att)"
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

      <el-divider content-position="left">
        <span class="text-slate-700">评论</span>
        <span v-if="commentThreads.length" class="text-slate-400 font-normal ml-2">{{ comments.length }}</span>
      </el-divider>
      <div class="space-y-0 mb-6 forum-comment-list forum-rte-image-host" @click="onRichAreaImageClick">
        <div
          v-for="thread in commentThreads"
          :key="thread.root.id"
          class="forum-comment-thread py-5 border-b border-slate-100 first:pt-1"
        >
          <div class="flex gap-3 items-start">
            <PreviewAvatar
              :size="40"
              :src="thread.root.authorAvatar"
              :fallback-text="thread.root.authorName || '用'"
              class="shrink-0"
            />
            <div class="flex-1 min-w-0 space-y-2">
              <div class="flex flex-wrap items-baseline gap-x-2 gap-y-1">
                <span class="font-semibold text-[#0f172a] text-sm">
                  {{ thread.root.authorName || `用户${thread.root.userId ?? '—'}` }}
                </span>
                <span
                  v-if="thread.root.levelLabel"
                  class="text-[10px] leading-none px-1.5 py-0.5 rounded bg-sky-100 text-sky-700 font-medium shrink-0"
                >
                  {{ thread.root.levelLabel }}
                </span>
                <span class="text-xs text-slate-400 shrink-0">#{{ thread.floor }} 楼</span>
                <span class="text-xs text-slate-400 shrink-0">{{ formatCommentTime(thread.root.createdAt) }}</span>
                <span class="flex-1 min-w-[8px]" />
                <el-button link type="primary" class="!px-1 !h-auto !py-0 shrink-0" @click="startReply(thread.root)">
                  回复
                </el-button>
                <el-button
                  v-if="canDeleteComment(thread.root)"
                  link
                  type="danger"
                  class="!px-1 !h-auto !py-0 shrink-0"
                  @click="removeComment(thread.root)"
                >
                  删除
                </el-button>
              </div>
              <div class="forum-comment-html ql-snow text-sm text-slate-800 leading-relaxed">
                <div class="ql-editor border-0 p-0" v-html="thread.root.content" />
              </div>

              <template v-if="thread.replies.length">
                <div class="mt-2 space-y-3 pl-3 ml-1 border-l-2 border-slate-200">
                  <div v-for="r in visibleReplies(thread)" :key="r.id" class="flex gap-2 items-start">
                    <PreviewAvatar
                      :size="28"
                      :src="r.authorAvatar"
                      :fallback-text="r.authorName || '用'"
                      class="shrink-0"
                    />
                    <div class="flex-1 min-w-0 space-y-1.5">
                      <div class="flex flex-wrap items-baseline gap-x-2 gap-y-1">
                        <span class="font-medium text-slate-800 text-sm">
                          {{ r.authorName || `用户${r.userId ?? '—'}` }}
                        </span>
                        <span
                          v-if="r.levelLabel"
                          class="text-[10px] leading-none px-1.5 py-0.5 rounded bg-slate-100 text-slate-600 shrink-0"
                        >
                          {{ r.levelLabel }}
                        </span>
                        <span class="text-xs text-slate-400 shrink-0">{{ formatCommentTime(r.createdAt) }}</span>
                        <span class="flex-1 min-w-[8px]" />
                        <el-button link type="primary" class="!px-1 !h-auto !py-0 shrink-0" @click="startReply(r)">回复</el-button>
                        <el-button
                          v-if="canDeleteComment(r)"
                          link
                          type="danger"
                          class="!px-1 !h-auto !py-0 shrink-0"
                          @click="removeComment(r)"
                        >
                          删除
                        </el-button>
                      </div>
                      <div v-if="replyParentLabel(r)" class="text-xs text-sky-600 font-medium">
                        回复 @{{ replyParentLabel(r) }}：
                      </div>
                      <div class="forum-comment-html ql-snow text-sm text-slate-800 leading-relaxed">
                        <div class="ql-editor border-0 p-0" v-html="r.content" />
                      </div>
                    </div>
                  </div>

                  <div v-if="thread.replies.length > COLLAPSED_PREVIEW && !isThreadExpanded(thread.root.id)" class="pt-0.5">
                    <el-button text type="primary" class="!px-0 !h-7 text-xs" @click="expandThread(thread.root.id)">
                      共 {{ thread.replies.length }} 条回复，点击查看
                    </el-button>
                  </div>
                  <div
                    v-if="isThreadExpanded(thread.root.id) && thread.replies.length > REPLY_PAGE_SIZE"
                    class="flex flex-wrap items-center gap-3 pt-1"
                  >
                    <el-pagination
                      small
                      background
                      layout="prev, pager, next, total"
                      :current-page="replyPageByRoot[thread.root.id] ?? 1"
                      :total="thread.replies.length"
                      :page-size="REPLY_PAGE_SIZE"
                      @current-change="(p: number) => setReplyPage(thread.root.id, p)"
                    />
                    <el-button text type="primary" class="!px-0 !h-7 text-xs" @click="collapseThread(thread.root.id)">
                      收起
                    </el-button>
                  </div>
                  <div
                    v-else-if="isThreadExpanded(thread.root.id) && thread.replies.length > COLLAPSED_PREVIEW"
                    class="pt-1"
                  >
                    <el-button text type="primary" class="!px-0 !h-7 text-xs" @click="collapseThread(thread.root.id)">
                      收起
                    </el-button>
                  </div>
                </div>
              </template>
            </div>
          </div>
        </div>
        <div v-if="!commentThreads.length" class="text-sm text-slate-400 py-8 text-center">暂无评论，来说两句吧～</div>
      </div>

      <div
        class="forum-composer-wrap rounded-xl border border-slate-200 bg-slate-50/90 p-4 shadow-sm forum-rte-image-host"
        @click="onRichAreaImageClick"
      >
        <div class="flex gap-3 items-start">
          <PreviewAvatar
            :key="`av-${auth.user?.id}-${auth.user?.avatar || ''}`"
            :size="40"
            :src="auth.user?.avatar"
            :fallback-text="auth.user?.displayName || auth.user?.username || '我'"
            class="shrink-0"
          />
          <div class="flex-1 min-w-0">
            <div
              v-if="replyTarget"
              class="text-xs text-slate-600 mb-2 rounded-lg bg-white border border-sky-100 px-3 py-2"
            >
              正在回复
              <span class="font-medium text-sky-700">
                {{ replyTarget.authorName || `用户${replyTarget.userId ?? '—'}` }}
              </span>
              <el-button link type="primary" class="!ml-2" @click="replyTarget = null">取消</el-button>
            </div>
            <div class="forum-quillary rounded-lg border border-slate-200/90 bg-white shadow-inner">
              <QuillEditor
                ref="commentQuillRef"
                v-model:content="commentHtml"
                content-type="html"
                theme="snow"
                class="wh-quill min-h-[120px]"
                :placeholder="commentPlaceholder"
              />
            </div>
            <div class="flex justify-end items-center mt-3 gap-2">
              <el-button type="primary" :loading="commentSubmitting" class="min-w-[88px]" @click="submitComment">
                发布
              </el-button>
            </div>
          </div>
        </div>
      </div>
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
          <div>
            <el-button size="small" @click="triggerPostFilePick">
              <el-icon class="mr-1"><Plus /></el-icon>选择文件上传
            </el-button>
            <input ref="postFileInput" type="file" style="display: none" @change="onPostFilePick" />
            <p v-if="!postAttachments.length" class="text-sm text-slate-400 mt-2 mb-0">暂无附件，可以上传追加</p>
          </div>
          <div v-if="postAttachments.length" class="grid grid-cols-1 sm:grid-cols-2 gap-3 mt-3">
            <div
              v-for="(a, i) in postAttachments"
              :key="(a.hash || 'u') + '-' + i"
              class="rounded-lg border border-slate-200 bg-white p-3"
            >
              <div class="flex items-center justify-between gap-2 mb-2">
                <div class="flex items-center gap-2 min-w-0">
                  <el-icon class="shrink-0 text-slate-500"><Document /></el-icon>
                  <span class="text-sm text-slate-600 truncate">{{ a.originalName }}</span>
                  <el-tag v-if="a.uploading" size="small" type="warning">上传中</el-tag>
                  <el-tag v-else size="small">{{ a.fileType }}</el-tag>
                </div>
                <el-button link type="danger" size="small" :disabled="a.uploading" @click="removePostAttach(i)">
                  <el-icon><Delete /></el-icon>移除
                </el-button>
              </div>
              <div v-if="isImageName(a.originalName)" class="space-y-2">
                <div class="negotiation-media-shell max-h-52">
                  <el-image
                    :src="draftPreviewUrl(a)"
                    fit="contain"
                    class="w-full max-h-52 rounded border"
                    :preview-src-list="[draftPreviewUrl(a)]"
                    preview-teleported
                    hide-on-click-modal
                  />
                </div>
              </div>
              <div v-else-if="isVideoName(a.originalName)" class="space-y-2">
                <div class="negotiation-media-shell negotiation-video-shell max-h-52">
                  <video
                    :src="draftPreviewUrl(a)"
                    controls
                    playsinline
                    class="w-full max-h-52 object-contain"
                    preload="metadata"
                  />
                </div>
                <el-button
                  size="small"
                  plain
                  type="primary"
                  :icon="VideoPlay"
                  :disabled="a.uploading"
                  @click="openPostEditVideo(draftPreviewUrl(a))"
                >
                  大屏播放
                </el-button>
              </div>
              <div v-else-if="isPdfName(a.originalName)" class="space-y-2">
                <iframe
                  v-if="draftPreviewUrl(a)"
                  class="w-full h-44 rounded border border-slate-200 bg-slate-50"
                  :src="draftPreviewUrl(a)"
                />
              </div>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="postEditOpen = false">取消</el-button>
        <el-button
          type="primary"
          :loading="postSaving"
          :disabled="postAttachments.some((x) => x.uploading)"
          @click="savePost"
        >
          保存
        </el-button>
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

    <el-dialog
      v-model="postEditVideoPreviewOpen"
      title="视频预览"
      width="min(920px, 96vw)"
      destroy-on-close
      align-center
      append-to-body
      @closed="postEditVideoPreviewUrl = ''"
    >
      <video
        v-if="postEditVideoPreviewUrl"
        :src="postEditVideoPreviewUrl"
        controls
        playsinline
        class="w-full max-h-[85vh] rounded-lg bg-black"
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
/* 帖子正文 / 评论 / 输入框：内嵌图统一为小缩略矩形，点击仍可全屏预览（覆盖 Quill 内联宽高） */
.forum-rte-image-host :deep(.ql-editor img),
.forum-comment-html :deep(.ql-editor img),
.forum-quillary :deep(.ql-editor img) {
  max-width: min(220px, 45vw) !important;
  max-height: 150px !important;
  width: auto !important;
  height: auto !important;
  object-fit: contain;
  object-position: center;
  vertical-align: top;
  display: inline-block;
  border-radius: 6px;
  border: 1px solid rgb(226 232 240 / 0.95);
  background: rgb(248 250 252);
  cursor: zoom-in;
  box-sizing: border-box;
}
/* 评论区：去掉 Quill  snow 默认 min-height（约 10em），避免短评论下出现大块空白 */
.forum-comment-html :deep(.ql-editor) {
  min-height: 0 !important;
}
.forum-comment-html :deep(p) {
  margin: 0.35em 0;
}
.forum-comment-html :deep(p:first-child) {
  margin-top: 0;
}
.forum-comment-html :deep(p:last-child) {
  margin-bottom: 0;
}
.forum-quillary :deep(.ql-toolbar.ql-snow),
.forum-quillary :deep(.ql-container.ql-snow) {
  display: block !important;
  width: 100% !important;
  box-sizing: border-box;
}
</style>
