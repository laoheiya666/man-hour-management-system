<template>
  <view class="page">
    <view v-if="pendingAdjustments.length" class="card adj">
      <text class="adj-head">待确认工时调整</text>
      <text v-if="fromAdjustmentId" class="adj-tip">已从通知带入，请优先处理高亮项。</text>
      <view
        v-for="row in pendingAdjustments"
        :key="row.id"
        class="adj-item"
        :class="{ adjHot: highlightAdjId === row.id }"
      >
        <text class="adj-main">
          {{ row.taskTitle || '任务' }}（ID {{ row.taskId }}）：{{ row.oldHours }} → {{ row.newHours }} 小时
        </text>
        <text v-if="row.reason" class="adj-reason">{{ row.reason }}</text>
        <view class="adj-btns">
          <button class="mini ok" size="mini" :loading="busyAdj === row.id + '-y'" @click="onRespond(row, true)">
            确认
          </button>
          <button class="mini no" size="mini" :loading="busyAdj === row.id + '-n'" @click="onRespond(row, false)">
            拒绝
          </button>
        </view>
      </view>
    </view>

    <view class="card hint">
      <text class="hint-text">需至少选择一个文件与一个视频，将分别调用 POST /api/files/upload（multipart + Authorization）。</text>
    </view>

    <view class="card file-row">
      <text class="label">文件</text>
      <button class="mini" size="mini" @click="pickFile">选择文件</button>
    </view>
    <view v-if="filePath" class="card path">{{ filePath }}</view>

    <view class="card file-row">
      <text class="label">视频</text>
      <button class="mini" size="mini" @click="pickVideo">选择视频</button>
    </view>
    <view v-if="videoPath" class="card path">{{ videoPath }}</view>

    <button class="btn" type="primary" :loading="uploading" @click="doUpload">上传</button>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad, onShow } from '@dcloudio/uni-app'
import { uploadFile } from '@/utils/upload'
import { listPendingAdjustments, respondAdjustment } from '@/api/workHourAdjustments'
import { useUserStore } from '@/stores/user'

const filePath = ref('')
const videoPath = ref('')
const taskId = ref('')
const uploading = ref(false)
const store = useUserStore()
const pendingAdjustments = ref([])
const highlightAdjId = ref(null)
const fromAdjustmentId = ref(false)
const busyAdj = ref('')

onLoad((q) => {
  if (q && q.taskId) taskId.value = q.taskId
  if (q && q.adjustment) {
    highlightAdjId.value = Number(q.adjustment) || null
    fromAdjustmentId.value = true
  }
})

onShow(() => {
  store.restoreFromStorage()
  void loadPending()
})

async function loadPending() {
  if (!store.token) {
    pendingAdjustments.value = []
    return
  }
  try {
    pendingAdjustments.value = await listPendingAdjustments({ page: 1, size: 50 })
  } catch {
    pendingAdjustments.value = []
  }
}

async function onRespond(row, ok) {
  if (!ok) {
    uni.showModal({
      title: '拒绝原因',
      editable: true,
      placeholderText: '请填写原因（必填，可与 WEB 端富文本对应为纯文本）',
      success: async (res) => {
        if (!res.confirm) return
        const reason = (res.content || '').trim()
        if (!reason) {
          uni.showToast({ title: '请填写拒绝原因', icon: 'none' })
          return
        }
        await doRespond(row, false, reason, undefined)
      },
    })
    return
  }
  await doRespond(row, true)
}

async function doRespond(row, ok, rejectReason, rejectReasonHtml) {
  busyAdj.value = `${row.id}-${ok ? 'y' : 'n'}`
  try {
    await respondAdjustment(row.id, ok, rejectReason, rejectReasonHtml)
    uni.showToast({ title: ok ? '已确认' : '已拒绝', icon: 'success' })
    await loadPending()
  } catch (e) {
    uni.showToast({ title: e.message || '操作失败', icon: 'none' })
  } finally {
    busyAdj.value = ''
  }
}

function pickFile() {
  // #ifdef H5 || APP-PLUS
  uni.chooseFile({
    count: 1,
    success: (res) => {
      const f = res.tempFiles[0]
      filePath.value = f.path || f.tempFilePath || ''
    },
    fail: () => {
      uni.showToast({ title: '选择失败', icon: 'none' })
    }
  })
  // #endif
  // #ifdef MP-WEIXIN
  uni.chooseMessageFile({
    count: 1,
    type: 'file',
    success: (res) => {
      const f = res.tempFiles[0]
      filePath.value = f.path
    },
    fail: () => {
      uni.showToast({ title: '选择失败', icon: 'none' })
    }
  })
  // #endif
}

function pickVideo() {
  uni.chooseVideo({
    sourceType: ['album', 'camera'],
    success: (res) => {
      videoPath.value = res.tempFilePath
    },
    fail: () => {
      uni.showToast({ title: '选择失败', icon: 'none' })
    }
  })
}

async function doUpload() {
  if (!filePath.value || !videoPath.value) {
    uni.showToast({ title: '请先选择文件与视频', icon: 'none' })
    return
  }
  uploading.value = true
  try {
    const extra = taskId.value ? { taskId: taskId.value } : {}
    await uploadFile(filePath.value, extra, { name: 'file' })
    await uploadFile(videoPath.value, { ...extra, kind: 'video' }, { name: 'file' })
    uni.showToast({ title: '上传成功', icon: 'success' })
  } catch (e) {
    uni.showToast({ title: e.message || '上传失败', icon: 'none' })
  } finally {
    uploading.value = false
  }
}
</script>

<style scoped lang="scss">
@import '@/uni.scss';

.page {
  padding: 24rpx;
  min-height: 100vh;
  box-sizing: border-box;
}

.card {
  background: $card-bg;
  border-radius: 16rpx;
  box-shadow: $shadow;
  border: 1rpx solid $border;
  margin-bottom: 20rpx;
  padding: 24rpx 28rpx;
}

.hint-text {
  font-size: 24rpx;
  color: $muted;
  line-height: 1.5;
}

.file-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.label {
  font-size: 28rpx;
  font-weight: 600;
  color: #0f172a;
}

.mini {
  background: #e2e8f0;
  color: #0f172a;
}

.path {
  font-size: 22rpx;
  color: #64748b;
  word-break: break-all;
}

.btn {
  margin-top: 12rpx;
  background: #0f172a !important;
  border-radius: 12rpx !important;
}

.adj-head {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 12rpx;
}

.adj-tip {
  display: block;
  font-size: 24rpx;
  color: #b45309;
  margin-bottom: 16rpx;
}

.adj-item {
  padding: 20rpx 0;
  border-top: 1rpx solid $border;
}

.adj-item:first-of-type {
  border-top: none;
  padding-top: 0;
}

.adjHot {
  background: #fffbeb;
  margin: 0 -28rpx;
  padding: 20rpx 28rpx !important;
  border-radius: 12rpx;
  border: 1rpx solid #fcd34d;
}

.adj-main {
  display: block;
  font-size: 26rpx;
  color: #334155;
  line-height: 1.4;
}

.adj-reason {
  display: block;
  font-size: 24rpx;
  color: $muted;
  margin-top: 8rpx;
}

.adj-btns {
  display: flex;
  gap: 16rpx;
  margin-top: 16rpx;
}

.mini.ok {
  background: #0f172a !important;
  color: #fff !important;
}

.mini.no {
  background: #e2e8f0 !important;
  color: #0f172a !important;
}
</style>
