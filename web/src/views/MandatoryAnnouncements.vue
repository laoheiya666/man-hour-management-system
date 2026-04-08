<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import * as annApi from '@/api/announcements'
import type { AnnouncementRow, MandatoryCheckResult } from '@/api/announcements'
import { useAuthStore } from '@/stores/auth'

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
  await loadCheck()
  await loadDetail()
})

watch(blockingId, () => void loadDetail())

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

async function tryContinue() {
  await loadCheck()
  if (check.value?.mustRead) {
    ElMessage.warning('请先阅读并确认当前必读公告')
    return
  }
  await goContinue()
}
</script>

<template>
  <div
    class="mandatory-page min-h-screen flex items-stretch justify-center py-10 px-4 bg-gradient-to-br from-[#0f172a] via-[#1e3a5f] to-[#0ea5e9]/35"
  >
    <div
      class="w-full max-w-2xl rounded-2xl shadow-2xl border border-white/10 overflow-hidden backdrop-blur-md bg-white/[0.97]"
    >
      <div
        class="px-8 pt-8 pb-6 bg-gradient-to-r from-amber-500/90 to-orange-500/90 text-white relative overflow-hidden"
      >
        <div class="absolute inset-0 opacity-20 bg-[radial-gradient(circle_at_30%_20%,#fff_0%,transparent_45%)]" />
        <div class="relative z-[1]">
          <p class="text-xs uppercase tracking-[0.2em] text-white/80 mb-1 font-medium">必读 · 仅展示当前一条</p>
          <h1 class="text-2xl font-bold tracking-tight m-0">请先阅读并确认本公告</h1>
          <p class="text-sm text-white/90 mt-2 mb-0 leading-relaxed">
            系统按置顶、等级排序后，每次只引导一条未完成必读；确认后可继续使用。
          </p>
        </div>
      </div>

      <div class="px-8 py-8">
        <el-skeleton v-if="loading" :rows="6" animated />
        <template v-else-if="check?.mustRead && detail">
          <div
            v-if="detail.pinned || check.blocking?.pinned"
            class="mb-4 inline-flex items-center gap-2 rounded-full bg-amber-100 text-amber-900 px-3 py-1 text-xs font-semibold"
          >
            <span class="h-2 w-2 rounded-full bg-amber-500 animate-pulse" />
            置顶公告
          </div>
          <h2 class="text-xl font-semibold text-[#0f172a] mb-4 m-0">{{ detail.title }}</h2>
          <div class="rounded-xl border border-slate-100 bg-slate-50/80 p-4 max-h-[50vh] overflow-y-auto">
            <div class="ql-snow ql-editor border-0 p-0 text-slate-800" v-html="detail.content" />
          </div>
          <div class="mt-6 flex flex-wrap gap-3">
            <el-button type="primary" size="large" class="!px-8" :loading="marking" @click="markRead">
              我已仔细阅读并确认
            </el-button>
          </div>
        </template>
        <template v-else>
          <el-result icon="success" title="暂无待处理必读" sub-title="您可以进入系统">
            <template #extra>
              <el-button type="primary" @click="goContinue">进入系统</el-button>
            </template>
          </el-result>
        </template>

        <el-divider class="!mt-8" />

        <div class="flex justify-center">
          <el-button text type="primary" @click="tryContinue">我已处理完，尝试进入</el-button>
        </div>
      </div>
    </div>
  </div>
</template>

<style scoped>
@import '@vueup/vue-quill/dist/vue-quill.snow.css';
</style>
