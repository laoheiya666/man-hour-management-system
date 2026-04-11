<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import * as annApi from '@/api/announcements'
import type { AnnouncementRow } from '@/api/announcements'
import AnnouncementAttachmentsView from '@/components/AnnouncementAttachmentsView.vue'
import { stripHtml } from '@/utils/stripHtml'
import { normalizePage } from '@/utils/pageData'

const loading = ref(false)
const rows = ref<AnnouncementRow[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 10 })
const keyword = ref('')
const mandatoryFilter = ref<boolean | undefined>(undefined)

const detailOpen = ref(false)
const detail = ref<AnnouncementRow | null>(null)
const detailLoading = ref(false)
const confirming = ref(false)

const route = useRoute()
const router = useRouter()

async function load() {
  loading.value = true
  try {
    const data = await annApi.listAnnouncements({
      page: page.current,
      size: page.size,
      keyword: keyword.value || undefined,
      mandatory: mandatoryFilter.value,
      withStats: true,
    })
    const n = normalizePage<AnnouncementRow>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    rows.value = []
    total.value = 0
    ElMessage.warning('无法加载公告')
  } finally {
    loading.value = false
  }
}

onMounted(() => void load())
useListAutoRefresh(load, 22000)

watch(
  () => route.query.id,
  () => consumeAnnouncementsRouteQuery(),
  { immediate: true }
)

let keywordDebounce: ReturnType<typeof setTimeout> | null = null
watch(keyword, () => {
  if (keywordDebounce) clearTimeout(keywordDebounce)
  keywordDebounce = setTimeout(() => {
    page.current = 1
    void load()
  }, 380)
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

async function openDetail(row: AnnouncementRow) {
  detailOpen.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await annApi.getAnnouncement(row.id, { withStats: true })
    await annApi.recordAnnouncementView(row.id)
    await load()
  } catch {
    detail.value = row
    ElMessage.warning('加载详情失败，展示列表数据')
  } finally {
    detailLoading.value = false
  }
}

/** 通知中心「前往公告」：?id= 打开对应详情并清掉 query，避免刷新重复弹出 */
async function openDetailFromQueryId(id: number) {
  detailOpen.value = true
  detailLoading.value = true
  detail.value = null
  try {
    detail.value = await annApi.getAnnouncement(id, { withStats: true })
    await annApi.recordAnnouncementView(id)
    await load()
    const q = { ...route.query } as Record<string, string | string[] | undefined>
    delete q.id
    await router.replace({ path: route.path, query: q })
  } catch {
    detailOpen.value = false
    ElMessage.warning('公告不存在或已删除')
    const q = { ...route.query } as Record<string, string | string[] | undefined>
    delete q.id
    await router.replace({ path: route.path, query: q })
  } finally {
    detailLoading.value = false
  }
}

function consumeAnnouncementsRouteQuery() {
  const raw = route.query.id
  if (raw == null || raw === '') return
  const id = Number(Array.isArray(raw) ? raw[0] : raw)
  if (!Number.isFinite(id) || id <= 0) return
  void openDetailFromQueryId(id)
}

async function confirmReadCurrent() {
  if (!detail.value) return
  confirming.value = true
  try {
    await annApi.markAnnouncementRead(detail.value.id)
    ElMessage.success('已确认阅读')
    detailOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '操作失败')
  } finally {
    confirming.value = false
  }
}
</script>

<template>
  <div class="wh-card p-6">
    <div class="flex flex-wrap items-center justify-between gap-4 mb-4">
      <div>
        <h2 class="text-lg font-semibold text-[#0f172a] m-0">公告列表</h2>
        <p class="text-xs text-slate-500 mt-1 mb-0">
          置顶、等级仅作展示排序；统计为全站累计浏览次数与确认人数（管理员可查看明细）。
        </p>
      </div>
      <div class="flex flex-wrap gap-2 items-center">
        <el-input
          v-model="keyword"
          placeholder="标题/正文（输入后自动查询）"
          clearable
          class="!w-72"
          @keyup.enter="search"
        />
        <el-select v-model="mandatoryFilter" placeholder="必读" clearable class="!w-32" @change="search">
          <el-option label="必读" :value="true" />
          <el-option label="非必读" :value="false" />
        </el-select>
        <el-button type="primary" @click="search">查询</el-button>
      </div>
    </div>
    <el-table v-loading="loading" :data="rows" stripe empty-text="暂无公告" @row-click="(r: AnnouncementRow) => openDetail(r)">
      <el-table-column label="标题" min-width="200">
        <template #default="{ row }">
          <div class="flex flex-wrap items-center gap-2">
            <el-tag v-if="row.pinned" type="warning" size="small" effect="dark">置顶</el-tag>
            <el-tag v-if="row.mandatory" type="danger" size="small">必读</el-tag>
            <el-tag v-if="row.attachments?.length" type="info" size="small" effect="plain">附件</el-tag>
            <span class="font-medium text-[#0f172a]">{{ row.title }}</span>
          </div>
        </template>
      </el-table-column>
      <el-table-column label="摘要" min-width="200" show-overflow-tooltip>
        <template #default="{ row }">
          {{ stripHtml(row.content) }}
        </template>
      </el-table-column>
      <el-table-column label="统计" min-width="140">
        <template #default="{ row }">
          <span class="text-xs text-slate-600">
            浏览 {{ row.stats?.totalViewEvents ?? 0 }} · 确认 {{ row.stats?.confirmedReaders ?? 0 }}
          </span>
        </template>
      </el-table-column>
      <el-table-column prop="sortLevel" label="等级" width="72" />
      <el-table-column prop="updateTime" label="更新时间" width="180" />
      <el-table-column label="操作" width="100" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" @click.stop="openDetail(row)">查看</el-button>
        </template>
      </el-table-column>
    </el-table>
    <div class="flex justify-end mt-4">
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

    <el-dialog v-model="detailOpen" :title="detail?.title || '公告详情'" width="820px" destroy-on-close>
      <el-skeleton v-if="detailLoading" :rows="8" animated />
      <div v-else-if="detail" class="space-y-4">
        <div class="flex flex-wrap gap-2">
          <el-tag v-if="detail.pinned" type="warning">置顶</el-tag>
          <el-tag v-if="detail.mandatory" type="danger">必读</el-tag>
          <el-tag v-if="detail.requireConfirm === false" type="info">浏览即计已读</el-tag>
        </div>
        <p v-if="detail.stats" class="text-sm text-slate-600 m-0">
          全站累计浏览事件 {{ detail.stats.totalViewEvents ?? 0 }}，独立浏览人数
          {{ detail.stats.uniqueViewers ?? 0 }}，已确认 {{ detail.stats.confirmedReaders ?? 0 }}
        </p>
        <div class="rounded-xl border border-slate-100 bg-slate-50/80 p-4 max-h-[50vh] overflow-y-auto">
          <div class="ql-snow ql-editor border-0 p-0" v-html="detail.content" />
        </div>
        <AnnouncementAttachmentsView :attachments="detail.attachments" />
        <div v-if="detail.mandatory && detail.requireConfirm !== false" class="flex flex-wrap gap-2">
          <el-button type="primary" :loading="confirming" @click="confirmReadCurrent">确认已读</el-button>
        </div>
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
@import '@vueup/vue-quill/dist/vue-quill.snow.css';
</style>
