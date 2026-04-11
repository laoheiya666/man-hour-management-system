<script setup lang="ts">
import { nextTick, reactive, ref } from 'vue'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import { ElMessage } from 'element-plus'
import * as annApi from '@/api/announcements'
import type { AnnouncementAttachment } from '@/api/announcements'
import AnnouncementAttachmentsEditor from '@/components/AnnouncementAttachmentsEditor.vue'

const editor = ref('')
/** 发布后强制重建富文本，清空 Quill 内部状态 */
const editorKey = ref(0)
const form = reactive({
  title: '',
  mandatory: true,
  pinned: false,
  sortLevel: 10,
  requireConfirm: true,
})
const publishing = ref(false)
const publishAttachments = ref<AnnouncementAttachment[]>([])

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
      attachments: publishAttachments.value.length ? publishAttachments.value : null,
    })
    ElMessage.success('已发布')
    form.title = ''
    form.mandatory = true
    form.pinned = false
    form.sortLevel = 10
    form.requireConfirm = true
    editor.value = ''
    publishAttachments.value = []
    editorKey.value += 1
    await nextTick()
  } catch (e) {
    ElMessage.error(e instanceof Error ? e.message : '发布失败')
  } finally {
    publishing.value = false
  }
}
</script>

<template>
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
      <el-form-item label="附件">
        <AnnouncementAttachmentsEditor v-model="publishAttachments" />
      </el-form-item>
      <el-form-item label="正文">
        <div class="announcement-quill-host">
          <QuillEditor
            :key="editorKey"
            v-model:content="editor"
            content-type="html"
            theme="snow"
            class="wh-quill announcement-editor"
          />
        </div>
      </el-form-item>
      <el-button type="primary" :loading="publishing" @click="publish">发布公告</el-button>
    </el-form>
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
