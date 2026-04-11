<script setup lang="ts">
import { computed } from 'vue'
import { resolveFileUrl } from '@/utils/fileUrl'

const props = withDefaults(
  defineProps<{
    /** 原始头像地址（相对或绝对），空则仅显示占位字 */
    src?: string | null
    size?: number
    /** 无图时圆圈内文字，默认取首字符 */
    fallbackText?: string
    /**
     * 是否允许点击放大预览（el-image）。布局顶栏头像等应关闭，避免与下拉菜单冲突。
     * 个人资料等需要查看大图时可设为 true。
     */
    previewable?: boolean
  }>(),
  { size: 40, fallbackText: 'U', previewable: false },
)

const fullUrl = computed(() => {
  const s = props.src?.trim()
  if (!s) return ''
  return resolveFileUrl(s) || ''
})

const letter = computed(() => {
  const f = props.fallbackText?.trim()
  return f && f.length ? f[0]! : 'U'
})
</script>

<template>
  <el-image
    v-if="fullUrl"
    :src="fullUrl"
    :preview-src-list="previewable ? [fullUrl] : undefined"
    :preview-teleported="previewable"
    :hide-on-click-modal="true"
    :preview-options="{ zIndex: 10050 }"
    fit="cover"
    class="wh-preview-avatar inline-block rounded-full overflow-hidden align-middle ring-1 ring-slate-200/80 shrink-0"
    :class="previewable ? 'cursor-zoom-in' : 'cursor-default'"
    :style="{ width: size + 'px', height: size + 'px' }"
  />
  <el-avatar v-else :size="size" class="shrink-0 !bg-slate-200">
    {{ letter }}
  </el-avatar>
</template>
