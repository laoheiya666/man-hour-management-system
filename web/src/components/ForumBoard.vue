<script setup lang="ts">
import { onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import { Document, View, Star, StarFilled, Delete, Plus, VideoPlay } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { uploadFile } from '@/api/files'
import * as forumApi from '@/api/forum'
import type { ForumPost } from '@/api/forum'
import { normalizePage } from '@/utils/pageData'
import { useAuthStore } from '@/stores/auth'
import LikeThumbIcon from '@/components/icons/LikeThumbIcon.vue'

const props = withDefaults(defineProps<{ adminMode?: boolean }>(), { adminMode: false })

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

const loading = ref(false)
const rows = ref<ForumPost[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 10 })
const keyword = ref('')
const mineOnly = ref(false)
/** 勿用 boolean 作 el-radio label，否则可能得到字符串 \"false\"（仍为 truthy）误判为收藏模式 */
const listScope = ref<'all' | 'favorites'>('all')
const hotPosts = ref<ForumPost[]>([])

// Image preview
const imagePreviewVisible = ref(false)
const imagePreviewUrls = ref<string[]>([])
const imagePreviewInitialIndex = ref(0)
const pdfPreviewVisible = ref(false)
const pdfPreviewUrl = ref('')
const pdfPreviewName = ref('')

const createOpen = ref(false)
const createForm = reactive({ title: '' })
const createHtml = ref('')
const creating = ref(false)
const createPendingFiles = ref<{ file: File; fileType: 'FILE' | 'VIDEO'; previewUrl?: string }[]>([])
const createPendingVideoDialogOpen = ref(false)
const createPendingVideoUrl = ref('')

type PostAtt = { hash: string; fileType: 'FILE' | 'VIDEO'; originalName: string; size: number }

const createFileInput = ref<HTMLInputElement | null>(null)

function triggerCreateFilePick() {
  createFileInput.value?.click()
}

function inferFileType(file: File): 'FILE' | 'VIDEO' {
  if (file.type.startsWith('video/')) return 'VIDEO'
  const n = file.name.toLowerCase()
  if (/\.(mp4|webm|ogg|mov|mkv|avi|m4v)$/.test(n)) return 'VIDEO'
  return 'FILE'
}

function forumBasePath() {
  return props.adminMode ? '/admin' : '/employee'
}

function goPost(id: number) {
  void router.push(`${forumBasePath()}/forum/post/${id}`)
}

function previewPendingFile(pf: { file: File; previewUrl?: string }) {
  if (pf.file.type.startsWith('image/')) {
    const url = pf.previewUrl || window.URL.createObjectURL(pf.file)
    imagePreviewUrls.value = [url]
    imagePreviewInitialIndex.value = 0
    imagePreviewVisible.value = true
  } else if (pf.file.type === 'application/pdf') {
    pdfPreviewUrl.value = pf.previewUrl || window.URL.createObjectURL(pf.file)
    pdfPreviewName.value = pf.file.name
    pdfPreviewVisible.value = true
  } else if (pf.file.type.startsWith('video/') && pf.previewUrl) {
    createPendingVideoUrl.value = pf.previewUrl
    createPendingVideoDialogOpen.value = true
  }
}

function openCreatePendingVideo(url: string) {
  createPendingVideoUrl.value = url
  createPendingVideoDialogOpen.value = true
}

watch(
  () => route.query.post,
  (pid) => {
    if (pid == null || pid === '') return
    const id = Number(pid)
    if (!Number.isFinite(id) || id <= 0) return
    void router.replace({ path: `${forumBasePath()}/forum/post/${id}`, query: { ...route.query, post: undefined } })
  },
  { immediate: true }
)

async function loadHot() {
  try {
    hotPosts.value = await forumApi.listHotPosts(10)
  } catch {
    hotPosts.value = []
  }
}

async function load(silent = false) {
  if (!silent) loading.value = true
  try {
    let data
    if (listScope.value === 'favorites') {
      data = await forumApi.listMyFavorites({
        page: page.current,
        size: page.size,
        keyword: keyword.value || undefined,
      })
    } else {
      data = await forumApi.listPosts({
        page: page.current,
        size: page.size,
        keyword: keyword.value || undefined,
        mine: mineOnly.value ? true : undefined,
      })
    }
    const n = normalizePage<ForumPost>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    if (!silent) {
      rows.value = []
      total.value = 0
      ElMessage.warning('无法加载帖子')
    }
  } finally {
    if (!silent) loading.value = false
  }
}

let forumListPoll: ReturnType<typeof setInterval> | null = null

function onForumVisibility() {
  if (!document.hidden) {
    void loadHot()
    void load(true)
  }
}

onMounted(() => {
  void loadHot()
  void load()
  forumListPoll = setInterval(() => {
    if (!document.hidden) {
      void loadHot()
      void load(true)
    }
  }, 8000)
  document.addEventListener('visibilitychange', onForumVisibility)
})

onUnmounted(() => {
  if (forumListPoll != null) {
    clearInterval(forumListPoll)
    forumListPoll = null
  }
  document.removeEventListener('visibilitychange', onForumVisibility)
})

function onPageChange(p: number) {
  page.current = p
  load()
}

function onSizeChange(s: number) {
  page.size = s
  page.current = 1
  load()
}

function search() {
  page.current = 1
  load()
}

function onCreateFilePick(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (!file) return
  let previewUrl: string | undefined
  if (file.type.startsWith('image/')) previewUrl = URL.createObjectURL(file)
  else if (file.type.startsWith('video/')) previewUrl = URL.createObjectURL(file)
  else if (file.type === 'application/pdf') previewUrl = URL.createObjectURL(file)
  createPendingFiles.value.push({ file, fileType: inferFileType(file), previewUrl })
}

function removeCreateFile(i: number) {
  const pf = createPendingFiles.value[i]
  if (pf?.previewUrl) window.URL.revokeObjectURL(pf.previewUrl)
  createPendingFiles.value.splice(i, 1)
}

async function onLike(row: ForumPost) {
  try {
    if (row.liked) {
      const res = await forumApi.unlikePost(row.id)
      row.liked = false
      row.likes = res.likes
      ElMessage.success('已取消点赞')
    } else {
      const res = await forumApi.likePost(row.id)
      row.liked = true
      row.likes = res.likes
      ElMessage.success('已点赞')
    }
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function onFavorite(row: ForumPost) {
  try {
    if (row.favorited) {
      const res = await forumApi.unfavoritePost(row.id)
      row.favorited = false
      row.favorites = res.favorites
      ElMessage.success('已取消收藏')
    } else {
      const res = await forumApi.favoritePost(row.id)
      row.favorited = true
      row.favorites = res.favorites
      ElMessage.success('已收藏')
    }
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  }
}

async function createTopic() {
  if (!createForm.title.trim()) {
    ElMessage.warning('请输入标题')
    return
  }
  const html = createHtml.value
  if (!html || html.trim() === '' || html === '<p><br></p>') {
    ElMessage.warning('请填写正文')
    return
  }
  creating.value = true
  try {
    const uploaded: PostAtt[] = []
    for (const pf of createPendingFiles.value) {
      const up = await uploadFile(pf.file)
      if (!up.hash) {
        ElMessage.warning(`跳过无效附件：${pf.file.name}`)
        continue
      }
      uploaded.push({
        hash: up.hash,
        fileType: pf.fileType,
        originalName: pf.file.name,
        size: pf.file.size,
      })
    }
    await forumApi.createPost({
      title: createForm.title,
      content: html,
      attachments: uploaded.length ? uploaded : undefined,
    })
    ElMessage.success('已发布')
    createOpen.value = false
    createForm.title = ''
    createHtml.value = ''
    // Cleanup preview URLs
    for (const pf of createPendingFiles.value) {
      if (pf.previewUrl) window.URL.revokeObjectURL(pf.previewUrl)
    }
    createPendingFiles.value = []
    page.current = 1
    await load()
    await loadHot()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '失败')
  } finally {
    creating.value = false
  }
}
</script>

<template>
  <div class="wh-card p-6 space-y-6">
    <div v-if="hotPosts.length" class="rounded-xl border border-amber-100 bg-gradient-to-r from-amber-50 to-orange-50 p-4">
      <div class="text-sm font-semibold text-amber-900 mb-2 flex items-center gap-2">
        <span class="inline-block h-2 w-2 rounded-full bg-red-500 animate-pulse" />
        热门话题
      </div>
      <el-carousel height="40px" direction="vertical" :autoplay="true" indicator-position="none">
        <el-carousel-item v-for="h in hotPosts" :key="h.id">
          <div
            class="flex items-center gap-3 text-sm cursor-pointer text-amber-950 hover:text-orange-700"
            @click="goPost(h.id)"
          >
            <el-tag size="small" type="danger" effect="plain">HOT</el-tag>
            <span class="truncate">{{ h.title }}</span>
            <span class="text-xs text-amber-800/80 shrink-0">赞 {{ h.likes ?? 0 }} · 评 {{ h.commentCount ?? 0 }}</span>
          </div>
        </el-carousel-item>
      </el-carousel>
    </div>

    <div class="flex flex-wrap items-center justify-between gap-4">
      <h2 class="text-lg font-semibold text-[#0f172a] m-0">论坛</h2>
      <div class="flex flex-wrap gap-2 items-center">
        <el-radio-group v-model="listScope" size="small" @change="search">
          <el-radio-button label="all">全部</el-radio-button>
          <el-radio-button label="favorites">我的收藏</el-radio-button>
        </el-radio-group>
        <el-switch v-if="listScope === 'all'" v-model="mineOnly" active-text="我的帖子" @change="search" />
        <el-input v-model="keyword" placeholder="标题/正文" clearable class="!w-44" @keyup.enter="search" />
        <el-button type="primary" @click="search">查询</el-button>
        <el-button type="success" @click="createOpen = true">发帖</el-button>
      </div>
    </div>

    <el-table v-loading="loading" :data="rows" stripe empty-text="暂无帖子" @row-click="(r: ForumPost) => goPost(r.id)">
      <el-table-column prop="id" label="#" width="72" />
      <el-table-column prop="title" label="主题" min-width="220" />
      <el-table-column label="作者" width="140">
        <template #default="{ row }">
          <span
            v-if="auth.user?.id != null && row.userId === auth.user.id"
            class="inline-flex items-center rounded px-2 py-0.5 text-xs font-medium bg-emerald-500 text-white"
          >
            自己
          </span>
          <span v-else class="text-slate-600">{{ row.authorName || `用户${row.userId ?? '—'}` }}</span>
        </template>
      </el-table-column>
      <el-table-column label="赞/收藏/评" min-width="200">
        <template #default="{ row }">
          <div class="flex flex-wrap items-center gap-x-1 gap-y-1 text-sm">
            <button
              type="button"
              class="inline-flex items-center gap-0.5 rounded border-0 bg-transparent px-1.5 py-0.5 text-slate-700 outline-none hover:bg-slate-100 focus-visible:ring-2 focus-visible:ring-slate-300/60"
              @click.stop="onLike(row)"
            >
              <LikeThumbIcon class="text-lg shrink-0" :class="row.liked ? 'text-rose-500' : 'text-slate-400'" />
              <span>{{ row.likes ?? 0 }}</span>
            </button>
            <span class="text-slate-300 px-0.5">|</span>
            <button
              type="button"
              class="inline-flex items-center gap-0.5 rounded border-0 bg-transparent px-1.5 py-0.5 text-slate-700 outline-none hover:bg-slate-100 focus-visible:ring-2 focus-visible:ring-slate-300/60"
              @click.stop="onFavorite(row)"
            >
              <el-icon class="text-lg" :class="row.favorited ? 'text-amber-500' : 'text-slate-400'">
                <StarFilled v-if="row.favorited" />
                <Star v-else />
              </el-icon>
              <span>{{ row.favorites ?? 0 }}</span>
            </button>
            <span class="text-slate-300 px-0.5">|</span>
            <span class="text-slate-600 tabular-nums">{{ row.commentCount ?? 0 }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="时间" width="180" />
      <el-table-column label="操作" width="88" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click.stop="goPost(row.id)">查看</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="flex justify-end">
      <el-pagination
        background
        layout="total, sizes, prev, pager, next"
        :total="total"
        :page-size="page.size"
        :current-page="page.current"
        :page-sizes="[10, 15, 20, 50, 100]"
        @current-change="onPageChange"
        @size-change="onSizeChange"
      />
    </div>

    <!-- 发帖对话框 -->
    <el-dialog v-model="createOpen" title="发帖" width="720px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="标题">
          <el-input v-model="createForm.title" placeholder="标题" />
        </el-form-item>
        <el-form-item label="正文（富文本，可插图粘贴）">
          <div class="forum-quillary rounded-lg border border-slate-200">
            <QuillEditor
              v-model:content="createHtml"
              content-type="html"
              theme="snow"
              class="wh-quill min-h-[200px]"
            />
          </div>
        </el-form-item>
        <el-form-item>
          <template #label>
            <div class="flex items-center gap-2">
              <span>附件</span>
              <span class="text-xs text-slate-400">支持图片、PDF、视频预览</span>
            </div>
          </template>
          <div class="mb-3">
            <div class="flex flex-wrap items-center gap-2">
              <el-button size="small" type="primary" plain @click="triggerCreateFilePick">
                <el-icon class="mr-1"><Plus /></el-icon>上传附件（自动识别类型）
              </el-button>
              <input ref="createFileInput" type="file" style="display: none" @change="onCreateFilePick" />
            </div>
            <p v-if="!createPendingFiles.length" class="text-sm text-slate-400 mt-2 mb-0">暂无附件，可以上传追加</p>
          </div>
          <!-- 附件列表展示 -->
          <div v-if="createPendingFiles.length" class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <div
              v-for="(pf, i) in createPendingFiles"
              :key="i"
              class="rounded-lg border border-slate-200 bg-white p-3"
            >
              <!-- 图片 -->
              <div v-if="pf.previewUrl && pf.file.type.startsWith('image/')" class="space-y-2">
                <div class="flex items-center justify-between">
                  <span class="text-sm text-slate-600 truncate">{{ pf.file.name }}</span>
                  <div class="flex gap-1">
                    <el-button link type="primary" size="small" @click="previewPendingFile(pf)">
                      <el-icon><View /></el-icon>预览
                    </el-button>
                    <el-button link type="danger" size="small" @click="removeCreateFile(i)">
                      <el-icon><Delete /></el-icon>移除
                    </el-button>
                  </div>
                </div>
                <div
                  class="h-40 rounded border overflow-hidden bg-slate-900/5 cursor-pointer select-none"
                  title="点击放大预览"
                  role="button"
                  tabindex="0"
                  @click="previewPendingFile(pf)"
                  @keydown.enter.prevent="previewPendingFile(pf)"
                >
                  <img
                    :src="pf.previewUrl"
                    class="w-full h-full object-contain bg-slate-50"
                    alt=""
                  />
                </div>
              </div>
              <!-- 视频 -->
              <div v-else-if="pf.previewUrl && pf.file.type.startsWith('video/')" class="space-y-2">
                <div class="flex items-center justify-between">
                  <span class="text-sm text-slate-600 truncate">{{ pf.file.name }}</span>
                  <div class="flex gap-1">
                    <el-button link type="primary" size="small" @click="openCreatePendingVideo(pf.previewUrl!)">
                      <el-icon><VideoPlay /></el-icon>大屏
                    </el-button>
                    <el-button link type="danger" size="small" @click="removeCreateFile(i)">
                      <el-icon><Delete /></el-icon>移除
                    </el-button>
                  </div>
                </div>
                <div class="h-40 rounded border overflow-hidden bg-black">
                  <video
                    :src="pf.previewUrl"
                    controls
                    playsinline
                    class="w-full h-full object-contain"
                    preload="metadata"
                    title="双击可打开大屏预览（与「大屏」相同）"
                    @dblclick.stop="openCreatePendingVideo(pf.previewUrl!)"
                  />
                </div>
              </div>
              <!-- PDF -->
              <div v-else-if="pf.previewUrl && pf.file.type === 'application/pdf'" class="space-y-2">
                <div class="flex items-center justify-between">
                  <span class="text-sm text-slate-600 truncate">{{ pf.file.name }}</span>
                  <div class="flex gap-1">
                    <el-button link type="primary" size="small" @click="previewPendingFile(pf)">
                      <el-icon><View /></el-icon>预览
                    </el-button>
                    <el-button link type="danger" size="small" @click="removeCreateFile(i)">
                      <el-icon><Delete /></el-icon>移除
                    </el-button>
                  </div>
                </div>
                <iframe :src="pf.previewUrl" class="w-full h-44 rounded border border-slate-200 bg-slate-50" />
              </div>
              <!-- 其它类型 -->
              <div v-else class="flex items-center justify-between py-2">
                <div class="flex items-center gap-2 min-w-0">
                  <el-icon class="shrink-0 text-slate-500"><Document /></el-icon>
                  <span class="text-sm text-slate-600 truncate">{{ pf.file.name }}</span>
                  <el-tag size="small">{{ pf.fileType }}</el-tag>
                </div>
                <el-button link type="danger" size="small" @click="removeCreateFile(i)">
                  <el-icon><Delete /></el-icon>移除
                </el-button>
              </div>
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createOpen = false">取消</el-button>
        <el-button type="primary" :loading="creating" @click="createTopic">发布</el-button>
      </template>
    </el-dialog>

    <!-- 图片预览 -->
    <el-image-viewer
      v-if="imagePreviewVisible"
      :url-list="imagePreviewUrls"
      :initial-index="imagePreviewInitialIndex"
      teleported
      @close="imagePreviewVisible = false"
    />

    <!-- PDF预览 -->
    <el-dialog v-model="pdfPreviewVisible" :title="pdfPreviewName" width="900px" destroy-on-close @closed="pdfPreviewUrl = ''">
      <iframe v-if="pdfPreviewUrl" class="w-full h-[75vh] rounded-lg border" :src="pdfPreviewUrl" />
    </el-dialog>

    <el-dialog
      v-model="createPendingVideoDialogOpen"
      title="视频预览"
      width="min(920px, 96vw)"
      destroy-on-close
      align-center
      append-to-body
      @closed="createPendingVideoUrl = ''"
    >
      <video
        v-if="createPendingVideoUrl"
        :src="createPendingVideoUrl"
        controls
        playsinline
        class="w-full max-h-[85vh] rounded-lg bg-black"
        autoplay
      />
    </el-dialog>
  </div>
</template>

<style scoped>
.wh-rich-html :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: 8px;
  cursor: pointer;
}
/* 发帖弹窗编辑器内图片：小缩略图，与帖子详情评论区一致 */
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
  cursor: pointer;
  box-sizing: border-box;
}
.forum-quillary :deep(.ql-toolbar.ql-snow),
.forum-quillary :deep(.ql-container.ql-snow) {
  display: block !important;
  width: 100% !important;
  box-sizing: border-box;
}
</style>
