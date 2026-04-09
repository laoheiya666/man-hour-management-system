<script setup lang="ts">
import { ref, watch } from 'vue'
import { QuillEditor } from '@vueup/vue-quill'
import '@vueup/vue-quill/dist/vue-quill.snow.css'
import { ElMessage } from 'element-plus'

const props = withDefaults(defineProps<{ title?: string }>(), {
  title: '填写拒绝原因',
})

const visible = defineModel<boolean>({ required: true })

const emit = defineEmits<{
  submit: [payload: { plain: string; html: string }]
}>()

const plain = ref('')
const quillHtml = ref('')

watch(visible, (v) => {
  if (v) {
    plain.value = ''
    quillHtml.value = ''
  }
})

function stripEmpty(html: string) {
  return html.replace(/<[^>]+>/g, '').replace(/&nbsp;/g, '').trim()
}

function onConfirm() {
  const h = quillHtml.value || ''
  const p = plain.value?.trim() || ''
  if (!p && (!h || stripEmpty(h) === '')) {
    ElMessage.warning('请填写拒绝原因（摘要或富文本至少一种）')
    return
  }
  emit('submit', { plain: p, html: h.trim() })
}
</script>

<template>
  <el-dialog
    v-model="visible"
    :title="props.title"
    width="580px"
    destroy-on-close
    align-center
    append-to-body
    class="adj-reject-reason-dialog"
  >
    <p class="text-xs text-slate-500 m-0 mb-3">说明会写入协商单，对方在「详情」中可查看完整内容。</p>
    <div class="space-y-3">
      <div>
        <div class="text-sm font-medium text-slate-700 mb-1">摘要（可选）</div>
        <el-input v-model="plain" type="textarea" :rows="2" placeholder="简短摘要，便于通知与列表展示" />
      </div>
      <div>
        <div class="text-sm font-medium text-slate-700 mb-1">详细说明（富文本）</div>
        <div class="negotiation-quill-host">
          <QuillEditor
            v-model:content="quillHtml"
            content-type="html"
            theme="snow"
            class="wh-quill negotiation-quill-editor-sm"
          />
        </div>
      </div>
    </div>
    <template #footer>
      <el-button @click="visible = false">取消</el-button>
      <el-button type="danger" @click="onConfirm">确认拒绝</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.negotiation-quill-host {
  display: block;
  width: 100%;
  min-width: 0;
}
.negotiation-quill-editor-sm {
  width: 100%;
  min-height: 160px;
}
.negotiation-quill-host :deep(.ql-toolbar.ql-snow),
.negotiation-quill-host :deep(.ql-container.ql-snow) {
  display: block !important;
  float: none !important;
  width: 100% !important;
  max-width: 100%;
  box-sizing: border-box;
}
.negotiation-quill-host :deep(.ql-toolbar.ql-snow) {
  border-radius: 8px 8px 0 0;
  border-color: rgb(226 232 240);
}
.negotiation-quill-host :deep(.ql-container.ql-snow) {
  min-height: 140px;
  border-top: 0 !important;
  border-radius: 0 0 8px 8px;
  border-color: rgb(226 232 240);
}
</style>
