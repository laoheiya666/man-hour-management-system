<script setup lang="ts">
import { onMounted, reactive, ref, watch } from 'vue'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import { ElMessage } from 'element-plus'
import * as annApi from '@/api/announcements'
import type { AnnouncementRow } from '@/api/announcements'
import { stripHtml } from '@/utils/stripHtml'
import { normalizePage } from '@/utils/pageData'
import { adminListRowSeq } from '@/utils/adminListSeq'

const editor = ref('')
const loading = ref(false)
const rows = ref<AnnouncementRow[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 15 })
const listKeyword = ref('')
const mandatoryFilter = ref<boolean | undefined>(undefined)

const form = reactive({
  title: '',
  mandatory: true,
  pinned: false,
  sortLevel: 10,
  requireConfirm: true,
})
const publishing = ref(false)

const editOpen = ref(false)
const editId = ref<number | null>(null)
const editForm = reactive({
  title: '',
  mandatory: true,
  pinned: false,
  sortLevel: 10,
  requireConfirm: true,
})
const editEditor = ref('')
const savingEdit = ref(false)

const readersOpen = ref(false)
const readersAnnId = ref<number | null>(null)
const readerLoading = ref(false)
const readerRows = ref<Record<string, unknown>[]>([])
const readerTotal = ref(0)
const readerPage = reactive({ current: 1, size: 10 })

async function load() {
  loading.value = true
  try {
    const data = await annApi.listAnnouncements({
      page: page.current,
      size: page.size,
      keyword: listKeyword.value || undefined,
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

onMounted(load)
useListAutoRefresh(load, 22000)

let listKeywordDebounce: ReturnType<typeof setTimeout> | null = null
watch(listKeyword, () => {
  if (listKeywordDebounce) clearTimeout(listKeywordDebounce)
  listKeywordDebounce = setTimeout(() => {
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

function searchList() {
  page.current = 1
  load()
}

async function publish() {
  if (!form.title.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  const html = editor.value
  if (!html || html.trim() === '' || html === '<p><br></p>') {
    ElMessage.warning('请填写正文')
    return
  }
  publishing.value = true
  try {
    await annApi.createAnnouncement({
      title: form.title,
      content: html,
      mandatory: form.mandatory,
      pinned: form.pinned,
      sortLevel: form.sortLevel,
      requireConfirm: form.requireConfirm,
    })
    ElMessage.success('已发布')
    form.title = ''
    editor.value = ''
    page.current = 1
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '发布失败')
  } finally {
    publishing.value = false
  }
}

async function openEdit(row: AnnouncementRow) {
  editId.value = row.id
  editForm.title = row.title
  editForm.mandatory = row.mandatory !== false
  editForm.pinned = row.pinned === true
  editForm.sortLevel = row.sortLevel ?? 0
  editForm.requireConfirm = row.requireConfirm !== false
  try {
    const full = await annApi.getAnnouncement(row.id, { withStats: false })
    editEditor.value = full.content || ''
  } catch {
    editEditor.value = row.content || ''
  }
  editOpen.value = true
}

async function saveEdit() {
  if (editId.value == null) return
  if (!editForm.title.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  const html = editEditor.value
  if (!html || html.trim() === '' || html === '<p><br></p>') {
    ElMessage.warning('请填写正文')
    return
  }
  savingEdit.value = true
  try {
    await annApi.updateAnnouncement(editId.value, {
      title: editForm.title.trim(),
      content: html,
      mandatory: editForm.mandatory,
      pinned: editForm.pinned,
      sortLevel: editForm.sortLevel,
      requireConfirm: editForm.requireConfirm,
    })
    ElMessage.success('已保存')
    editOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    savingEdit.value = false
  }
}

async function openReaders(row: AnnouncementRow) {
  readersAnnId.value = row.id
  readerPage.current = 1
  readersOpen.value = true
  await fetchReaders()
}

async function fetchReaders() {
  if (readersAnnId.value == null) return
  readerLoading.value = true
  try {
    const data = await annApi.listAnnouncementReaders(readersAnnId.value, {
      page: readerPage.current,
      size: readerPage.size,
    })
    const n = normalizePage<Record<string, unknown>>(data as never)
    readerRows.value = n.rows
    readerTotal.value = n.total
  } catch {
    readerRows.value = []
    readerTotal.value = 0
  } finally {
    readerLoading.value = false
  }
}
</script>

<template>
  <div class="space-y-6">
    <div class="wh-card p-6">
      <h2 class="text-lg font-semibold text-[#0f172a] mb-4">发布公告（富文本）</h2>
      <el-form label-position="top">
        <el-form-item label="标题">
          <el-input v-model="form.title" placeholder="公告标题" />
        </el-form-item>
        <el-form-item label="必读">
          <el-switch v-model="form.mandatory" />
        </el-form-item>
        <el-form-item label="置顶（全站仅存一条置顶；新置顶会取消其它）">
          <el-switch v-model="form.pinned" />
        </el-form-item>
        <el-form-item label="等级排序（越大越靠前）">
          <el-input-number v-model="form.sortLevel" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="必读须手动确认">
          <el-switch v-model="form.requireConfirm" />
          <span class="text-xs text-slate-500 ml-2">关闭则员工打开即计浏览，不要求点确认</span>
        </el-form-item>
        <el-form-item label="正文">
          <!-- Element Plus 表单项内容为 flex 横向；Quill 会把工具栏插成编辑区的兄弟节点，必须包一层块级容器否则工具栏与正文并排导致宽度错位 -->
          <div class="announcement-quill-host">
            <QuillEditor
              v-model:content="editor"
              content-type="html"
              theme="snow"
              class="wh-quill announcement-editor"
            />
          </div>
        </el-form-item>
        <el-button type="primary" :loading="publishing" @click="publish">发布到服务器</el-button>
      </el-form>
    </div>

    <div class="wh-card p-6">
      <h3 class="text-base font-semibold text-[#0f172a] m-0 mb-3">公告列表</h3>
      <div class="flex flex-wrap gap-2 mb-4">
        <el-input v-model="listKeyword" placeholder="标题/正文（输入后自动查询）" clearable class="!w-72" />
        <el-select
          v-model="mandatoryFilter"
          placeholder="必读"
          clearable
          class="!w-32"
          @change="searchList"
        >
          <el-option label="必读" :value="true" />
          <el-option label="非必读" :value="false" />
        </el-select>
      </div>
      <el-table v-loading="loading" :data="rows" empty-text="暂无公告">
        <el-table-column label="序列" width="72" align="center">
          <template #default="{ $index }">{{ adminListRowSeq(page.current, page.size, $index) }}</template>
        </el-table-column>
        <el-table-column prop="id" label="公告ID" width="88" />
        <el-table-column prop="title" label="标题" min-width="160" />
        <el-table-column label="摘要（stripHtml）" min-width="240" show-overflow-tooltip>
          <template #default="{ row }">
            {{ stripHtml(row.content) }}
          </template>
        </el-table-column>
        <el-table-column label="必读" width="88">
          <template #default="{ row }">
            <el-tag v-if="row.mandatory" type="danger" size="small">是</el-tag>
            <span v-else class="text-slate-400">否</span>
          </template>
        </el-table-column>
        <el-table-column label="置顶" width="72">
          <template #default="{ row }">
            <el-tag v-if="row.pinned" type="warning" size="small">顶</el-tag>
            <span v-else class="text-slate-400">—</span>
          </template>
        </el-table-column>
        <el-table-column prop="sortLevel" label="等级" width="72" />
        <el-table-column label="浏览/确认" min-width="120">
          <template #default="{ row }">
            <span class="text-xs text-slate-600">
              事件 {{ row.stats?.totalViewEvents ?? 0 }} · 人数 {{ row.stats?.uniqueViewers ?? 0 }} · 确认
              {{ row.stats?.confirmedReaders ?? 0 }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="updateTime" label="更新时间" width="180" />
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" @click="openReaders(row)">浏览记录</el-button>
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
    </div>

    <el-dialog v-model="editOpen" title="编辑公告" width="720px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item label="标题">
          <el-input v-model="editForm.title" />
        </el-form-item>
        <el-form-item label="必读">
          <el-switch v-model="editForm.mandatory" />
        </el-form-item>
        <el-form-item label="置顶">
          <el-switch v-model="editForm.pinned" />
        </el-form-item>
        <el-form-item label="等级排序">
          <el-input-number v-model="editForm.sortLevel" :min="0" :max="9999" />
        </el-form-item>
        <el-form-item label="必读须确认">
          <el-switch v-model="editForm.requireConfirm" />
        </el-form-item>
        <el-form-item label="正文">
          <div class="announcement-quill-host">
            <QuillEditor
              v-model:content="editEditor"
              content-type="html"
              theme="snow"
              class="wh-quill announcement-editor"
            />
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editOpen = false">取消</el-button>
        <el-button type="primary" :loading="savingEdit" @click="saveEdit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="readersOpen" title="浏览与确认记录" width="800px" destroy-on-close @opened="fetchReaders">
      <el-table v-loading="readerLoading" :data="readerRows" size="small">
        <el-table-column label="序列" width="64" align="center">
          <template #default="{ $index }">{{ adminListRowSeq(readerPage.current, readerPage.size, $index) }}</template>
        </el-table-column>
        <el-table-column prop="userId" label="用户ID" width="88" />
        <el-table-column prop="displayName" label="显示名" min-width="120" show-overflow-tooltip />
        <el-table-column prop="username" label="登录名" width="120" show-overflow-tooltip />
        <el-table-column prop="viewCount" label="浏览次数" width="96" />
        <el-table-column prop="confirmedAt" label="确认时间" min-width="160" />
        <el-table-column prop="lastViewAt" label="最后浏览" min-width="160" />
      </el-table>
      <div class="flex justify-end mt-3">
        <el-pagination
          v-model:current-page="readerPage.current"
          v-model:page-size="readerPage.size"
          :total="readerTotal"
          layout="total, prev, pager, next"
          @current-change="fetchReaders"
          @size-change="fetchReaders"
        />
      </div>
    </el-dialog>
  </div>
</template>

<style scoped>
.announcement-quill-host {
  display: block;
  width: 100%;
  min-width: 0;
}
.announcement-editor {
  width: 100%;
  min-height: 220px;
}
.announcement-quill-host :deep(.ql-toolbar.ql-snow),
.announcement-quill-host :deep(.ql-container.ql-snow) {
  display: block !important;
  float: none !important;
  width: 100% !important;
  max-width: 100%;
  box-sizing: border-box;
}
.announcement-quill-host :deep(.ql-toolbar.ql-snow) {
  border-radius: 8px 8px 0 0;
  border-color: rgb(226 232 240);
}
.announcement-quill-host :deep(.ql-container.ql-snow) {
  min-height: 180px;
  border-top: 0 !important;
  border-radius: 0 0 8px 8px;
  border-color: rgb(226 232 240);
}
</style>
