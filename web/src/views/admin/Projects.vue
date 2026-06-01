<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import * as projectsApi from '@/api/projects'
import type { Project } from '@/api/projects'
import * as catApi from '@/api/projectCategories'
import type { ProjectCategory } from '@/api/projectCategories'
import * as levelTierApi from '@/api/levelTiers'
import type { LevelTier } from '@/api/levelTiers'
import * as usersApi from '@/api/users'
import type { User } from '@/api/users'
import * as tasksApi from '@/api/tasks'
import { uploadFile } from '@/api/files'
import { normalizePage } from '@/utils/pageData'
import { isElMessageBoxCancel } from '@/utils/elMessageBox'
import {
  SYSTEM_SETTING_KEYS,
  getSystemSettings,
} from '@/api/systemSettings'
import { useDisplaySettingsStore } from '@/stores/displaySettings'
import { projectAssignmentTagProps } from '@/utils/taskStatus'
import { adminListRowSeq } from '@/utils/adminListSeq'
import {
  assigneeSelectLabel,
  projectMinLevelScore,
  usersEligibleForProject,
} from '@/utils/taskAssigneeOptions'
import { resolveFileUrl, triggerFileDownload } from '@/utils/fileUrl'
import { useListAutoRefresh } from '@/utils/useListAutoRefresh'
import { dateRangeShortcuts, localYmd } from '@/utils/listDateQuery'

const router = useRouter()
const displaySettings = useDisplaySettingsStore()
const loading = ref(false)
const rows = ref<Project[]>([])
const total = ref(0)
const page = reactive({ current: 1, size: 20 })
/** 与 el-table 自定义排序一致：levelLimit | stdWorkHour | createdAt | updatedAt | assignmentStatus */
const sortBy = ref<string | undefined>(undefined)
const sortOrder = ref<'asc' | 'desc' | undefined>(undefined)
const filters = reactive({
  keyword: '',
  categoryId: undefined as number | undefined,
  /** 按等级档筛选：选中档位的 band_min，对应项目 level_limit 精确匹配；清空则不限 */
  levelTierBandMin: undefined as number | undefined,
  dateRange: [] as string[],
  /** UNASSIGNED 未分配 | ASSIGNED 已分配 | ALL 全部；默认全部 */
  assignmentStatus: 'ALL' as 'UNASSIGNED' | 'ASSIGNED' | 'ALL',
})

const categoryOptions = ref<ProjectCategory[]>([])
const levelTierOptions = ref<LevelTier[]>([])
/** 按项目创建日期，仅本地日历今日（与创建时间范围可切换） */
const onlyTodayCreated = ref(false)

/** 下拉项：若当前项目最低分不在任何档位，补一条便于保留原值 */
const levelTierSelectOptions = computed((): LevelTier[] => {
  const base = levelTierOptions.value
  const v = form.levelLimit
  if (!base.length || v == null) return base
  if (base.some((t) => t.bandMin === v)) return base
  return [
    ...base,
    {
      id: -1,
      sortOrder: 9999,
      label: `未匹配档位（当前 ${v}）`,
      bandMin: v,
      bandMax: v,
    },
  ]
})

function tierOptionLabel(t: LevelTier) {
  if (t.id < 0) return `${t.label} — 请到「等级 / 设置」对齐档位或改选下方档位`
  return `${t.label}（用户分数 ${t.bandMin}–${t.bandMax}，项目要求最低分 ${t.bandMin}）`
}

const dialogVisible = ref(false)
const dialogMode = ref<'create' | 'edit'>('create')
const editingId = ref<number | null>(null)
/** 独立附件列表（与描述分离，保存时写入 attachments） */
type ProjectFormAttachment = {
  objectKey?: string
  fileHash?: string
  originalName: string
  url: string
}

const form = reactive({
  name: '',
  description: '',
  categoryId: undefined as number | undefined,
  levelLimit: 0,
  stdWorkHour: 8 as number,
  noFilesConfirmed: false,
  attachments: [] as ProjectFormAttachment[],
})
const saving = ref(false)
const attachmentInputRef = ref<HTMLInputElement | null>(null)

/** 附件区图片点击放大 */
const imagePreviewVisible = ref(false)
const imagePreviewUrls = ref<string[]>([])
const imagePreviewInitialIndex = ref(0)
let descQuill: any = null

const editorOptions = {
  theme: 'snow',
  modules: {
    toolbar: [
      [{ header: [1, 2, false] }],
      [{ size: ['small', false, 'large', 'huge'] }],
      ['bold', 'italic', 'underline', 'strike'],
      [{ list: 'ordered' }, { list: 'bullet' }],
      [{ color: [] }, { background: [] }],
      ['link', 'image'],
      ['clean'],
    ],
  },
}

async function insertImageToDesc(file: File) {
  if (!descQuill) return
  try {
    const r = await uploadFile(file)
    const url = (r.url || '').trim()
    if (!url) {
      ElMessage.error(`上传未返回地址：${file.name}`)
      return
    }
    const index = descQuill.getSelection(true)?.index ?? descQuill.getLength()
    descQuill.insertEmbed(index, 'image', url, 'user')
    descQuill.setSelection(index + 1)
  } catch {
    ElMessage.error(`图片上传失败：${file.name}`)
  }
}

function onDescEditorReady(quill: any) {
  descQuill = quill
  const toolbar = quill.getModule('toolbar') as { addHandler: (name: string, fn: () => void) => void } | undefined
  toolbar?.addHandler('image', () => {
    const input = document.createElement('input')
    input.type = 'file'
    input.accept = 'image/*'
    input.multiple = true
    input.onchange = () => {
      const files = input.files ? Array.from(input.files) : []
      input.value = ''
      for (const f of files) {
        if (f.type.startsWith('image/')) void insertImageToDesc(f)
      }
    }
    input.click()
  })
  quill.root.addEventListener(
    'paste',
    (e: ClipboardEvent) => {
      const items = e.clipboardData?.items
      if (!items?.length) return
      const images: File[] = []
      for (let i = 0; i < items.length; i++) {
        const file = items[i].getAsFile()
        if (file && file.type.startsWith('image/')) images.push(file)
      }
      if (!images.length) return
      e.preventDefault()
      void (async () => {
        for (const img of images) await insertImageToDesc(img)
      })()
    },
    true
  )
}

function isImageFileName(name: string) {
  return /\.(png|jpe?g|gif|webp|bmp|svg|ico)$/i.test(name)
}

function isVideoFileName(name: string) {
  return /\.(mp4|webm|ogg|mov|mpe?g)$/i.test(name)
}

function videoMimeHint(name: string) {
  const n = name.toLowerCase()
  if (n.endsWith('.webm')) return 'video/webm'
  if (n.endsWith('.ogg')) return 'video/ogg'
  if (n.endsWith('.mov')) return 'video/quicktime'
  if (n.endsWith('.mpeg') || n.endsWith('.mpg')) return 'video/mpeg'
  return 'video/mp4'
}

function openAttachmentImagePreview(url: string) {
  const imgs = form.attachments
    .filter((a) => isImageFileName(a.originalName))
    .map((a) => resolveFileUrl(a.url))
  if (!imgs.length) return
  imagePreviewUrls.value = imgs
  imagePreviewInitialIndex.value = Math.max(0, imgs.indexOf(url))
  imagePreviewVisible.value = true
}

function triggerAttachmentPicker() {
  attachmentInputRef.value?.click()
}

async function onAttachmentFilesChange(e: Event) {
  const input = e.target as HTMLInputElement
  const files = input.files ? Array.from(input.files) : []
  input.value = ''
  if (!files.length || form.noFilesConfirmed) return
  const seen = new Set(form.attachments.map((a) => a.objectKey || a.fileHash || '').filter(Boolean))
  let ok = 0
  for (const file of files) {
    try {
      const r = await uploadFile(file)
      const objectKey = (r.objectKey || '').trim()
      const fileHash = (r.hash || '').trim()
      const uniq = objectKey || fileHash
      if (!uniq || !r.url) {
        ElMessage.error(`上传未返回地址：${file.name}`)
        continue
      }
      if (seen.has(uniq)) continue
      seen.add(uniq)
      form.attachments.push({
        objectKey: objectKey || undefined,
        fileHash: fileHash || undefined,
        originalName: file.name || 'file',
        url: r.url,
      })
      ok += 1
    } catch {
      ElMessage.error(`上传失败：${file.name}`)
    }
  }
  if (ok > 0) ElMessage.success(ok > 1 ? `已添加 ${ok} 个文件` : '已添加文件')
}

function removeAttachment(index: number) {
  form.attachments.splice(index, 1)
}

function downloadAttachment(a: ProjectFormAttachment) {
  triggerFileDownload(a.url, a.originalName || 'download', a.objectKey)
}

async function loadCategoryOptions() {
  try {
    categoryOptions.value = await catApi.listProjectCategoriesAll()
  } catch {
    categoryOptions.value = []
  }
}

async function loadLevelTierOptions() {
  try {
    levelTierOptions.value = await levelTierApi.listLevelTiersAll()
  } catch {
    levelTierOptions.value = []
  }
}

async function onProjectDialogOpen() {
  await loadCategoryOptions()
  await loadLevelTierOptions()
}

function onCategoryChange() {
  const id = form.categoryId
  if (id == null) return
  const c = categoryOptions.value.find((x) => x.id === id)
  if (!c) return
  if (!c.isOther) {
    form.stdWorkHour = Number(c.defaultStdHours ?? 0)
  } else {
    form.stdWorkHour = Number(c.defaultStdHours ?? 0)
  }
}

function onOnlyTodayCreatedChange(on: boolean) {
  if (on) {
    const t = localYmd()
    filters.dateRange = [t, t]
  } else {
    filters.dateRange = []
  }
  /* 由下方对 dateRange 的 watch 统一 page=1 并 load */
}

watch(
  () => filters.dateRange,
  (dr) => {
    if (!onlyTodayCreated.value) return
    const t = localYmd()
    if (!dr || dr.length !== 2 || dr[0] !== t || dr[1] !== t) {
      onlyTodayCreated.value = false
    }
  },
  { deep: true },
)

async function load() {
  loading.value = true
  try {
    let from: string | undefined
    let to: string | undefined
    if (onlyTodayCreated.value) {
      const t = localYmd()
      from = t
      to = t
    } else if (filters.dateRange.length === 2) {
      ;[from, to] = filters.dateRange
    }
    const lv = filters.levelTierBandMin
    const data = await projectsApi.listProjects({
      page: page.current,
      size: page.size,
      keyword: filters.keyword || undefined,
      categoryId: filters.categoryId,
      levelMin: lv,
      levelMax: lv,
      createdFrom: from,
      createdTo: to,
      sortBy: sortBy.value,
      sortOrder: sortOrder.value,
      assignmentStatus: filters.assignmentStatus,
    })
    const n = normalizePage<Project>(data as never)
    rows.value = n.rows
    total.value = n.total
  } catch {
    rows.value = []
    total.value = 0
    ElMessage.warning('无法加载项目列表')
  } finally {
    loading.value = false
  }
}

/** 列表时间展示 */
function fmtDt(v: string | undefined) {
  if (v == null || v === '') return '—'
  const s = String(v)
  return s.includes('T') ? s.replace('T', ' ').slice(0, 19) : s.slice(0, 19)
}

let keywordDebounce: ReturnType<typeof setTimeout> | undefined
watch(
  () => filters.keyword,
  () => {
    if (keywordDebounce) clearTimeout(keywordDebounce)
    keywordDebounce = setTimeout(() => {
      page.current = 1
      void load()
    }, 400)
  }
)

watch(
  () => [filters.categoryId, filters.levelTierBandMin, filters.dateRange, filters.assignmentStatus],
  () => {
    page.current = 1
    void load()
  },
  { deep: true }
)

onMounted(() => {
  void Promise.all([loadCategoryOptions(), loadLevelTierOptions()]).then(() => load())
})
useListAutoRefresh(() => load(), 25000)

function onSortChange(payload: { prop?: string; order?: string | null }) {
  const prop = payload.prop
  const order = payload.order
  if (!prop || order == null) {
    sortBy.value = undefined
    sortOrder.value = undefined
  } else {
    sortBy.value = prop
    sortOrder.value = order === 'ascending' ? 'asc' : 'desc'
  }
  page.current = 1
  void load()
}

function onPageChange(p: number) {
  page.current = p
  load()
}

function onSizeChange(s: number) {
  page.size = s
  page.current = 1
  load()
}

function openCreate() {
  dialogMode.value = 'create'
  editingId.value = null
  form.name = ''
  form.description = '<p><br></p>'
  form.categoryId = undefined
  form.levelLimit = 0
  form.stdWorkHour = 8
  form.noFilesConfirmed = false
  form.attachments = []
  dialogVisible.value = true
}

async function openEdit(row: Project) {
  dialogMode.value = 'edit'
  editingId.value = row.id
  try {
    const detail = await projectsApi.getProject(row.id)
    form.name = detail.name || detail.title || ''
    const raw = detail.description || detail.content || ''
    form.description = raw && raw.trim() !== '' ? raw : '<p><br></p>'
    form.categoryId = detail.categoryId
    form.levelLimit = detail.levelLimit ?? 0
    form.stdWorkHour = Number(detail.stdWorkHour ?? 0)
    form.noFilesConfirmed = !!detail.noFilesConfirmed
    form.attachments = mapDetailAttachments(detail.attachments)
  } catch {
    form.name = row.name || row.title || ''
    const raw = row.description || row.content || ''
    form.description = raw && raw.trim() !== '' ? raw : '<p><br></p>'
    form.categoryId = row.categoryId
    form.levelLimit = row.levelLimit ?? 0
    form.stdWorkHour = Number(row.stdWorkHour ?? 0)
    form.noFilesConfirmed = !!row.noFilesConfirmed
    form.attachments = mapDetailAttachments(row.attachments)
  }
  dialogVisible.value = true
}

function mapDetailAttachments(raw: Project['attachments'] | undefined): ProjectFormAttachment[] {
  if (!raw?.length) return []
  const out: ProjectFormAttachment[] = []
  for (const a of raw) {
      const objectKey = (a.objectKey || '').trim()
      const fileHash = (a.fileHash || a.hash || '').trim()
      const url = (a.url || '').trim()
      const name = (a.originalName || 'file').trim()
      if ((!objectKey && !fileHash) || !url) continue
      out.push({
        objectKey: objectKey || undefined,
        fileHash: fileHash || undefined,
        originalName: name || 'file',
        url,
      })
  }
  return out
}

function onNoFilesChange(val: boolean) {
  if (val) {
    form.attachments = []
  }
}

async function save() {
  if (!form.name.trim()) {
    ElMessage.warning('请填写名称')
    return
  }
  saving.value = true
  try {
    const html = form.description
    const attachments: { objectKey?: string; hash?: string; fileHash?: string; originalName: string }[] = form.noFilesConfirmed
      ? []
      : form.attachments
          .filter((a) => !!(a.objectKey || a.fileHash))
          .map((a) => ({
            objectKey: a.objectKey,
            hash: a.fileHash,
            fileHash: a.fileHash,
            originalName: a.originalName,
          }))

    const body: Record<string, unknown> = {
      name: form.name,
      description: html,
      content: html,
      levelLimit: form.levelLimit,
      stdWorkHour: form.stdWorkHour,
      categoryId: form.categoryId ?? null,
      noFilesConfirmed: form.noFilesConfirmed,
      attachments,
    }
    if (dialogMode.value === 'create') {
      await projectsApi.createProject(body)
      ElMessage.success('已创建')
    } else if (editingId.value != null) {
      await projectsApi.updateProject(editingId.value, body)
      ElMessage.success('已保存')
    }
    dialogVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '保存失败')
  } finally {
    saving.value = false
  }
}

async function remove(row: Project) {
  try {
    await ElMessageBox.confirm(`确定删除项目「${row.name}」？`, '提示', { type: 'warning' })
    await projectsApi.deleteProject(row.id)
    ElMessage.success('已删除')
    await load()
  } catch (e: unknown) {
    if (isElMessageBoxCancel(e)) return
    ElMessage.error(e instanceof Error ? e.message : '删除失败')
  }
}

// Assign task from project
const assignOpen = ref(false)
const assignProject = ref<Project | null>(null)
const assignForm = reactive({
  assigneeId: undefined as number | undefined,
  title: '',
  submitDeadline: '' as string,
})
const assigning = ref(false)
const userOptions = ref<User[]>([])
async function loadUserOptions() {
  try {
    const u = await usersApi.listUsers({ page: 1, size: 200 })
    userOptions.value = (normalizePage<User>(u as never).rows).filter((x) => x.role === 'USER')
  } catch {
    userOptions.value = []
  }
}

const assignEligibleUsers = computed(() => usersEligibleForProject(userOptions.value, assignProject.value))

function buildDefaultSubmitDeadline(timeHms: string) {
  const raw = (timeHms || '18:00:00').trim().split(':')
  const hh = Math.min(23, Math.max(0, parseInt(raw[0] || '18', 10) || 18))
  const mm = Math.min(59, Math.max(0, parseInt(raw[1] || '0', 10) || 0))
  const ss = Math.min(59, Math.max(0, parseInt(raw[2] || '0', 10) || 0))
  const pad = (n: number) => String(n).padStart(2, '0')
  const d = new Date()
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(hh)}:${pad(mm)}:${pad(ss)}`
}

function assertSubmitDeadlineInFutureOrToast(deadlineStr: string | undefined | null): boolean {
  if (deadlineStr == null || String(deadlineStr).trim() === '') return true
  const raw = String(deadlineStr).trim()
  const normalized = raw.includes('T') ? raw : raw.replace(' ', 'T')
  const ms = Date.parse(normalized)
  if (Number.isNaN(ms)) {
    ElMessage.warning('提交截止时间格式无效')
    return false
  }
  if (ms <= Date.now()) {
    ElMessage.warning('提交截止时间不能早于当前时间，请重新选择')
    return false
  }
  return true
}

async function openAssignFromProject(project: Project) {
  assignProject.value = project
  assignForm.assigneeId = undefined
  assignForm.title = project.name || ''
  await loadUserOptions()
  try {
    const settings = await getSystemSettings()
    const t = settings[SYSTEM_SETTING_KEYS.taskDefaultSubmitDeadlineTime]
    if (t) {
      assignForm.submitDeadline = buildDefaultSubmitDeadline(t)
    }
  } catch {
    assignForm.submitDeadline = buildDefaultSubmitDeadline('18:00:00')
  }
  assignOpen.value = true
}

async function submitAssignFromProject() {
  if (!assignProject.value || !assignForm.assigneeId) {
    ElMessage.warning('请选择负责人')
    return
  }
  if (!assertSubmitDeadlineInFutureOrToast(assignForm.submitDeadline)) return
  assigning.value = true
  try {
    const body: Record<string, unknown> = {
      projectId: assignProject.value.id,
      assigneeId: assignForm.assigneeId,
      title: assignForm.title || assignProject.value.name || undefined,
    }
    if (assignForm.submitDeadline) {
      body.submitDeadline = assignForm.submitDeadline
    }
    await tasksApi.createTask(body)
    ElMessage.success('已分配任务')
    assignOpen.value = false
    // Navigate to tasks page
    router.push('/admin/tasks')
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '分配失败')
  } finally {
    assigning.value = false
  }
}
</script>

<template>
  <div class="wh-card p-6">
    <div class="flex flex-wrap items-center justify-between gap-4 mb-4">
      <h2 class="text-lg font-semibold text-[#0f172a]">项目管理</h2>
      <el-button type="success" @click="openCreate">新建项目</el-button>
    </div>

    <div class="flex flex-wrap gap-2 mb-2 items-center">
      <el-input v-model="filters.keyword" placeholder="标题/分类" clearable class="!w-[28rem]" />
      <el-select v-model="filters.categoryId" placeholder="项目分类" clearable class="!w-44" filterable>
        <el-option v-for="c in categoryOptions" :key="c.id" :label="c.name" :value="c.id" />
      </el-select>
      <el-select v-model="filters.assignmentStatus" placeholder="分配状态" class="!w-36">
        <el-option label="未分配" value="UNASSIGNED" />
        <el-option label="已分配" value="ASSIGNED" />
        <el-option label="全部" value="ALL" />
      </el-select>
      <el-select
        v-model="filters.levelTierBandMin"
        placeholder="按等级要求筛选"
        clearable
        filterable
        class="!w-[280px]"
      >
        <el-option
          v-for="t in levelTierOptions"
          :key="'flt-' + t.id"
          :label="tierOptionLabel(t)"
          :value="t.bandMin"
        />
      </el-select>
      <div
        class="project-filter-daterange shrink-0"
        style="--el-date-editor-daterange-width: var(--wh-daterange-filter-width)"
      >
        <el-date-picker
          v-model="filters.dateRange"
          type="daterange"
          unlink-panels
          range-separator="~"
          start-placeholder="创建起"
          end-placeholder="创建止"
          value-format="YYYY-MM-DD"
          :shortcuts="dateRangeShortcuts"
          class="!w-full"
        />
      </div>
      <div
        class="flex items-center gap-2 h-8 px-2 rounded-lg border border-slate-200 bg-slate-50/80 shrink-0"
        title="按项目创建日期，仅保留本地日历今日"
      >
        <el-switch v-model="onlyTodayCreated" size="small" @change="onOnlyTodayCreatedChange" />
        <span class="text-xs text-slate-600 whitespace-nowrap">仅看今日创建</span>
      </div>
    </div>
    <p class="text-xs text-slate-500 mb-4">
      条件变更后自动查询（关键字约 0.4s 防抖）。默认<strong>分配状态为全部</strong>；可选用「未分配 / 已分配」过滤。未分配指无有效占用任务（仅过期或已取消视为可再分配）；已分配指存在未过期且未取消的任务。选一个等级档即只显示该项目最低分对应该档的项目；清空则不限。
    </p>

    <el-table
      v-loading="loading"
      :data="rows"
      stripe
      empty-text="暂无数据"
      style="width: 100%"
      @sort-change="onSortChange"
      class="projects-admin-table"
    >
      <el-table-column label="序列" width="72" align="center">
        <template #default="{ $index }">{{ adminListRowSeq(page.current, page.size, $index) }}</template>
      </el-table-column>
      <el-table-column prop="id" label="项目ID" width="88" />
      <el-table-column prop="name" label="名称" min-width="140" />
      <el-table-column label="分类" width="120">
        <template #default="{ row }">{{ row.categoryName || row.category || row.code || '—' }}</template>
      </el-table-column>
      <el-table-column prop="levelLimit" label="等级下限" min-width="260" sortable="custom" show-overflow-tooltip>
        <template #default="{ row }">{{ (row.levelLimitLabel || row.levelLimit) ?? '—' }}</template>
      </el-table-column>
      <el-table-column prop="stdWorkHour" label="标准工时" width="120" sortable="custom">
        <template #default="{ row }">{{ row.stdWorkHour ?? '—' }}</template>
      </el-table-column>
      <el-table-column
        prop="lastCompletedWorkHours"
        label="最后完成工时（实际结算）"
        min-width="220"
        sortable="custom"
        header-cell-class-name="wh-th-nowrap"
      >
        <template #default="{ row }">
          {{ row.lastCompletedWorkHours != null && row.lastCompletedWorkHours !== '' ? row.lastCompletedWorkHours : '—' }}
        </template>
      </el-table-column>
      <el-table-column label="附件状态" width="140">
        <template #default="{ row }">
          <el-tag v-if="(row.attachmentCount ?? 0) > 0" type="success" size="small">有附件（{{ row.attachmentCount }}）</el-tag>
          <el-tag v-else-if="row.noFilesConfirmed" type="info" size="small">已确认无附件</el-tag>
          <span v-else>无附件</span>
        </template>
      </el-table-column>
      <el-table-column prop="createdAt" label="创建时间" width="178" sortable="custom">
        <template #default="{ row }">{{ fmtDt(row.createdAt) }}</template>
      </el-table-column>
      <el-table-column prop="updatedAt" label="修改时间" width="178" sortable="custom">
        <template #default="{ row }">{{ fmtDt(row.updatedAt) }}</template>
      </el-table-column>
      <el-table-column prop="assignmentStatus" label="分配状态" width="120" sortable="custom">
        <template #default="{ row }">
          <el-tag
            size="small"
            v-bind="
              projectAssignmentTagProps(!!row.hasAssignedTask, displaySettings.projectAssignmentUi)
            "
          >
            {{ row.assignmentLabel || (row.hasAssignedTask ? '已分配' : '未分配') }}
          </el-tag>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="220" fixed="right">
        <template #default="{ row }">
          <el-tooltip v-if="row.hasAssignedTask" content="已分配任务的项目不可编辑，入账工时请走工时协商中心" placement="top">
            <span class="inline-block">
              <el-button link type="primary" disabled>编辑</el-button>
            </span>
          </el-tooltip>
          <el-button v-else link type="primary" @click="openEdit(row)">编辑</el-button>
          <el-button
            v-if="!row.hasAssignedTask"
            link
            type="success"
            @click="openAssignFromProject(row)"
          >
            分配任务
          </el-button>
          <el-button link type="danger" @click="remove(row)">删除</el-button>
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

    <el-dialog
      v-model="dialogVisible"
      :title="dialogMode === 'create' ? '新建项目' : '编辑项目'"
      width="820px"
      top="8vh"
      destroy-on-close
      @open="onProjectDialogOpen"
    >
      <el-form label-position="top">
        <el-form-item label="名称" required>
          <el-input v-model="form.name" placeholder="项目名称" />
        </el-form-item>
        <el-form-item label="项目分类（预填标准工时；「其他项目」默认 0，可改下方工时）">
          <el-select
            v-model="form.categoryId"
            placeholder="选择分类"
            clearable
            filterable
            class="project-dialog-select"
            @change="onCategoryChange"
          >
            <el-option v-for="c in categoryOptions" :key="c.id" :label="`${c.name}（默认 ${c.defaultStdHours}h）`" :value="c.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="项目描述">
          <div class="project-desc-host">
            <QuillEditor
              v-model:content="form.description"
              content-type="html"
              theme="snow"
              :options="editorOptions"
              class="wh-quill project-desc-editor"
              @ready="onDescEditorReady"
            />
          </div>
        </el-form-item>

        <el-form-item label="附件">
          <input
            ref="attachmentInputRef"
            type="file"
            multiple
            class="sr-only"
            :disabled="form.noFilesConfirmed"
            @change="onAttachmentFilesChange"
          />
          <div class="project-attachment-block">
            <el-button type="primary" plain :disabled="form.noFilesConfirmed" @click="triggerAttachmentPicker">
              上传文件
            </el-button>
            <p class="text-xs text-slate-500 mt-2 mb-0">
              支持一次多选，不限制扩展名（含 zip/rar 等压缩包及各类文档）；上传后在下方展示，可预览图片/视频或下载文件，并可单独移除。
            </p>
            <div v-if="form.attachments.length" class="project-attachment-list mt-3">
            <div
              v-for="(a, idx) in form.attachments"
              :key="(a.objectKey || a.fileHash || 'x') + '-' + idx"
              class="project-attachment-card"
            >
              <div class="project-attachment-preview">
                <img
                  v-if="isImageFileName(a.originalName)"
                  :src="resolveFileUrl(a.url)"
                  :alt="a.originalName"
                  class="project-attachment-thumb"
                  @click="openAttachmentImagePreview(a.url)"
                />
                <video
                  v-else-if="isVideoFileName(a.originalName)"
                  :key="resolveFileUrl(a.url)"
                  class="project-attachment-video"
                  controls
                  playsinline
                  preload="metadata"
                >
                  <source :src="resolveFileUrl(a.url)" :type="videoMimeHint(a.originalName)" />
                </video>
                <div v-else class="project-attachment-file">
                  <span class="project-attachment-name" :title="a.originalName">{{ a.originalName }}</span>
                </div>
              </div>
              <div class="project-attachment-actions">
                <span v-if="isImageFileName(a.originalName) || isVideoFileName(a.originalName)" class="project-attachment-name-inline" :title="a.originalName">
                  {{ a.originalName }}
                </span>
                <el-button link type="primary" size="small" @click="downloadAttachment(a)">下载</el-button>
                <el-button link type="danger" size="small" :disabled="form.noFilesConfirmed" @click="removeAttachment(idx)">
                  移除
                </el-button>
              </div>
            </div>
            </div>
            <p v-else class="text-xs text-slate-400 mt-3 mb-0">暂无附件</p>
          </div>
        </el-form-item>
        <el-form-item label="等级下限" required>
          <el-select
            v-if="levelTierOptions.length"
            v-model="form.levelLimit"
            placeholder="选择档位"
            filterable
            class="project-dialog-select"
          >
            <el-option
              v-for="t in levelTierSelectOptions"
              :key="t.id"
              :label="tierOptionLabel(t)"
              :value="t.bandMin"
            />
          </el-select>
          <el-input-number v-else v-model="form.levelLimit" :min="0" :max="100" class="project-dialog-inputnum" />
          <p class="text-xs text-slate-500 mt-1">
            在「等级 / 设置」中维护头衔与分数段；选项对应员工参与该项目所需的最低等级分（与任务校验一致）。
          </p>
        </el-form-item>
        <el-form-item label="标准工时">
          <el-input-number
            v-model="form.stdWorkHour"
            :min="0"
            :precision="2"
            :step="0.5"
            class="project-dialog-inputnum"
          />
          <p class="text-xs text-slate-500 mt-1 m-0">最小 0 小时；为 0 表示无固定合同标准工时，入账按起止时间或审核/协商规则。</p>
        </el-form-item>

        <el-form-item>
          <el-checkbox v-model="form.noFilesConfirmed" @change="onNoFilesChange">
            确认本项目无独立附件（仅清空下方附件列表，不影响描述中的图文内容；非遗漏上传，对员工可见说明）
          </el-checkbox>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <el-image-viewer
      v-if="imagePreviewVisible"
      :url-list="imagePreviewUrls"
      :initial-index="imagePreviewInitialIndex"
      teleported
      @close="imagePreviewVisible = false"
    />

    <!-- Assign Task Dialog -->
    <el-dialog v-model="assignOpen" title="从项目分配任务" width="560px" destroy-on-close>
      <el-form label-position="top">
        <el-form-item>
          <template #label>
            <div class="flex items-center gap-2">
              <span>项目名称</span>
              <el-tag type="primary" size="small" v-if="assignProject">{{ assignProject.name }}</el-tag>
            </div>
          </template>
          <p class="text-xs text-slate-500 m-0">基于当前选中的项目直接创建任务，无需再次选择项目。</p>
        </el-form-item>
        <el-form-item label="负责人" required>
          <el-select
            v-model="assignForm.assigneeId"
            filterable
            placeholder="选择员工（已按项目等级要求筛选）"
            class="!w-full"
          >
            <el-option
              v-for="u in assignEligibleUsers"
              :key="u.id"
              :label="assigneeSelectLabel(u)"
              :value="u.id"
            />
          </el-select>
          <p v-if="assignProject" class="text-xs text-slate-500 m-0 mt-1">
            仅显示等级分 ≥ 本项目最低 {{ projectMinLevelScore(assignProject) }} 分的员工；选项中含头衔与等级分。
          </p>
          <p v-if="assignEligibleUsers.length === 0" class="text-xs text-amber-600 m-0 mt-1">
            暂无满足条件的员工，请提高员工等级分或调整项目等级下限。
          </p>
        </el-form-item>
        <el-form-item label="任务标题">
          <el-input v-model="assignForm.title" placeholder="可选；默认为项目名称" />
        </el-form-item>
        <el-form-item label="提交截止时间">
          <el-date-picker
            v-model="assignForm.submitDeadline"
            type="datetime"
            value-format="YYYY-MM-DD HH:mm:ss"
            placeholder="默认取自系统设置（当天该时刻）"
            class="!w-full"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="assignOpen = false">取消</el-button>
        <el-button type="primary" :loading="assigning" @click="submitAssignFromProject">确定</el-button>
      </template>
    </el-dialog>

  </div>
</template>

<style scoped>
/* 覆盖 Element Plus 默认 daterange 宽度；与全局 --wh-daterange-filter-width 一致 */
.project-filter-daterange {
  flex: 0 0 auto;
  width: var(--el-date-editor-daterange-width, var(--wh-daterange-filter-width));
  max-width: 100%;
  overflow: hidden;
  border-radius: var(--el-border-radius-base);
}
.project-filter-daterange :deep(.el-date-editor--daterange.el-input__wrapper) {
  box-sizing: border-box;
  width: 100% !important;
  max-width: 100% !important;
  --el-date-editor-daterange-width: 100% !important;
}
/* 弹窗内下拉：不占满整行，宽度随内容在合理范围内 */
.project-dialog-select {
  width: min(100%, 22rem);
}
.project-dialog-inputnum {
  width: min(100%, 12rem);
}
.project-desc-host {
  display: block;
  width: 100%;
}
.project-desc-editor {
  width: 100%;
}
.project-desc-host :deep(.ql-toolbar.ql-snow),
.project-desc-host :deep(.ql-container.ql-snow) {
  display: block !important;
  float: none !important;
  width: 100% !important;
}
.project-desc-host :deep(.ql-toolbar.ql-snow) {
  border-radius: 8px 8px 0 0;
}
.project-desc-host :deep(.ql-container.ql-snow) {
  min-height: 8rem !important;
  height: 10rem;
  border-top: 0 !important;
  border-radius: 0 0 8px 8px;
}
.project-desc-host :deep(.ql-editor) {
  min-height: 8rem !important;
  padding-top: 12px;
  box-sizing: border-box;
}
.project-attachment-block {
  width: 100%;
}
.sr-only {
  position: absolute;
  width: 1px;
  height: 1px;
  padding: 0;
  margin: -1px;
  overflow: hidden;
  clip: rect(0, 0, 0, 0);
  white-space: nowrap;
  border: 0;
}
.project-attachment-list {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}
.project-attachment-card {
  width: 200px;
  border: 1px solid #e2e8f0;
  border-radius: 10px;
  background: #fafbfc;
  overflow: visible;
}
.project-attachment-preview {
  min-height: 112px;
  display: flex;
  align-items: center;
  justify-content: center;
  background: #fff;
  border-radius: 10px 10px 0 0;
  overflow: hidden;
}
.project-attachment-preview:has(.project-attachment-video) {
  overflow: visible;
}
.project-attachment-thumb {
  max-width: 100%;
  max-height: 140px;
  object-fit: contain;
  cursor: zoom-in;
}
.project-attachment-video {
  width: 100%;
  max-height: 160px;
  vertical-align: middle;
  object-fit: contain;
  background: #0f172a;
  /* 缓解 Chrome 在带 transform 的弹层内硬件合成导致 video 黑屏 */
  transform: translateZ(0);
  -webkit-transform: translateZ(0);
}
.project-attachment-file {
  padding: 12px;
  text-align: center;
}
.project-attachment-name {
  font-size: 12px;
  color: #334155;
  word-break: break-all;
  display: -webkit-box;
  line-clamp: 3;
  -webkit-line-clamp: 3;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.project-attachment-actions {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px;
  padding: 8px;
  border-top: 1px solid #e2e8f0;
  background: #f8fafc;
}
.project-attachment-name-inline {
  flex: 1 1 100%;
  font-size: 11px;
  color: #64748b;
  word-break: break-all;
  margin-bottom: 2px;
}
.projects-admin-table :deep(.wh-th-nowrap .cell) {
  white-space: nowrap;
}
</style>
