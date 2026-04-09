<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import * as annApi from '@/api/announcements'
import type { AnnouncementRow, MandatoryCheckResult } from '@/api/announcements'
import { useAuthStore } from '@/stores/auth'
import AnnouncementAttachmentsView from '@/components/AnnouncementAttachmentsView.vue'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const check = ref<MandatoryCheckResult | null>(null)
const detail = ref<AnnouncementRow | null>(null)
const loading = ref(false)
const marking = ref(false)

const blockingId = computed(() => check.value?.blocking?.id ?? null)

async function loadCheck() {
  check.value = await annApi.mandatoryCheck()
}

async function loadDetail() {
  const id = blockingId.value
  if (id == null) {
    detail.value = null
    return
  }
  loading.value = true
  try {
    detail.value = await annApi.getAnnouncement(id)
    await annApi.recordAnnouncementView(id)
  } catch {
    detail.value = null
    ElMessage.warning('无法加载必读公告')
  } finally {
    loading.value = false
  }
}

onMounted(async () => {
  window.addEventListener('wh-mandatory-refresh', onMandatorySocketRefresh)
  await loadCheck()
  await loadDetail()
})

onUnmounted(() => {
  window.removeEventListener('wh-mandatory-refresh', onMandatorySocketRefresh)
})

watch(blockingId, () => void loadDetail())

function onMandatorySocketRefresh() {
  void loadCheck().then(() => loadDetail())
}

async function markRead() {
  const id = blockingId.value
  if (id == null) return
  marking.value = true
  try {
    await annApi.markAnnouncementRead(id)
    ElMessage.success('已确认阅读')
    await loadCheck()
    if (!check.value?.mustRead) {
      await goContinue()
    }
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    marking.value = false
  }
}

async function goContinue() {
  const q = route.query.redirect as string | undefined
  if (q) {
    await router.replace(q)
    return
  }
  const path = auth.user?.role === 'ADMIN' ? '/admin/dashboard' : '/employee/dashboard'
  await router.replace(path)
}
</script>

<template>
  <div
    class="mandatory-page min-h-screen flex items-center justify-center py-6 sm:py-10 px-4 bg-gradient-to-br from-[#0f172a] via-[#1e3a5f] to-[#0ea5e9]/30"
  >
    <div
      class="mandatory-card w-full max-w-2xl rounded-2xl shadow-2xl shadow-slate-900/25 border border-white/15 overflow-hidden backdrop-blur-md bg-white/[0.98] max-h-[min(calc(100dvh-2rem),56rem)] flex flex-col"
    >
      <div
        class="shrink-0 px-6 sm:px-8 pt-6 sm:pt-7 pb-5 bg-gradient-to-r from-amber-500 to-orange-500 text-white relative overflow-hidden"
      >
        <div class="absolute inset-0 opacity-25 bg-[radial-gradient(ellipse_80%_120%_at_20%_-20%,#fff_0%,transparent_50%)]" />
        <div class="relative z-[1]">
          <p class="text-[11px] uppercase tracking-[0.18em] text-white/85 mb-1.5 font-medium">
            必读 · 仅展示当前一条
          </p>
          <h1 class="text-xl sm:text-2xl font-bold tracking-tight m-0 leading-snug">请先阅读并确认本公告</h1>
          <p class="text-sm text-white/90 mt-2 mb-0 leading-relaxed max-w-xl">
            系统按置顶、等级排序后，每次只引导一条未完成必读；确认后可继续使用。
          </p>
        </div>
      </div>

      <div class="px-6 sm:px-8 py-5 sm:py-6 flex-1 min-h-0 overflow-y-auto overscroll-contain mandatory-scroll">
        <el-skeleton v-if="loading" :rows="5" animated />
        <template v-else-if="check?.mustRead && detail">
          <div class="space-y-4">
            <div
              v-if="detail.pinned || check.blocking?.pinned"
              class="inline-flex items-center gap-2 rounded-full bg-amber-100 text-amber-900 px-3 py-1 text-xs font-semibold"
            >
              <span class="h-2 w-2 rounded-full bg-amber-500 animate-pulse shrink-0" />
              置顶公告
            </div>
            <h2 class="text-lg sm:text-xl font-semibold text-[#0f172a] m-0 leading-snug pr-1">
              {{ detail.title }}
            </h2>
            <div
              class="rounded-xl border border-slate-200/90 bg-gradient-to-b from-slate-50/95 to-slate-50/80 p-4 sm:p-5 shadow-inner shadow-slate-200/40"
            >
              <div
                class="ql-snow ql-editor border-0 p-0 text-slate-800 text-[15px] leading-relaxed"
                v-html="detail.content"
              />
            </div>
            <AnnouncementAttachmentsView
              class="relative z-0 overflow-visible"
              :attachments="detail.attachments"
            />
          </div>
        </template>
        <template v-else>
          <el-result class="!py-4" icon="success" title="暂无待处理必读" sub-title="您可以进入系统">
            <template #extra>
              <el-button type="primary" @click="goContinue">进入系统</el-button>
            </template>
          </el-result>
        </template>
      </div>

      <div
        v-if="check?.mustRead && detail && !loading"
        class="shrink-0 px-6 sm:px-8 py-4 border-t border-slate-200/80 bg-gradient-to-b from-slate-50/95 to-white"
      >
        <el-button type="primary" size="large" class="!px-8 w-full sm:w-auto" :loading="marking" @click="markRead">
          我已仔细阅读并确认
        </el-button>
      </div>
    </div>
  </div>
</template>

<style scoped>
@import '@vueup/vue-quill/dist/vue-quill.snow.css';

.mandatory-scroll {
  scrollbar-gutter: stable;
}
</style>
