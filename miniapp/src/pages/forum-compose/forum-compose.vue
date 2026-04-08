<template>
  <view class="page">
    <view class="card block">
      <text class="label">标题</text>
      <input v-model="title" class="inp" placeholder="帖子标题" />
      <text class="label">正文</text>
      <textarea v-model="content" class="ta" placeholder="正文（纯文本，换行保留）" />
      <text class="label">附件（可选）</text>
      <view class="row-btns">
        <button class="mini" size="mini" @click="pickFile('FILE')">选择文件</button>
        <button class="mini" size="mini" @click="pickFile('VIDEO')">选择视频</button>
      </view>
      <view v-for="(p, i) in pending" :key="i" class="pending">
        <text class="p-name">{{ p.fileType }} · {{ p.path.split('/').pop() }}</text>
        <text class="p-remove" @click="removePending(i)">移除</text>
      </view>
      <button class="btn primary" :loading="submitting" @click="submit">发布</button>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { post } from '@/utils/request'
import { uploadFile } from '@/utils/upload'
import { useUserStore } from '@/stores/user'

const title = ref('')
const content = ref('')
const pending = ref([])
const submitting = ref(false)
const store = useUserStore()

function pickFile(fileType) {
  if (fileType === 'VIDEO') {
    uni.chooseVideo({
      sourceType: ['album', 'camera'],
      success: (res) => {
        if (res.tempFilePath) {
          pending.value.push({ path: res.tempFilePath, fileType })
        }
      }
    })
    return
  }
  if (typeof uni.chooseFile === 'function') {
    uni.chooseFile({
      count: 1,
      success: (res) => {
        const path =
          (res.tempFilePaths && res.tempFilePaths[0]) ||
          (res.tempFiles && res.tempFiles[0] && (res.tempFiles[0].path || res.tempFiles[0].tempFilePath))
        if (path) pending.value.push({ path, fileType })
      }
    })
    return
  }
  uni.chooseMessageFile({
    count: 1,
    type: 'file',
    success: (res) => {
      const f = res.tempFiles && res.tempFiles[0]
      if (f && f.path) pending.value.push({ path: f.path, fileType })
    }
  })
}

function removePending(i) {
  pending.value.splice(i, 1)
}

function toPostHtml(text) {
  const raw = String(text || '').trim()
  if (!raw) return ''
  const esc = raw
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/\n/g, '<br/>')
  return `<p>${esc}</p>`
}

async function submit() {
  if (!title.value.trim()) {
    uni.showToast({ title: '请填写标题', icon: 'none' })
    return
  }
  const html = toPostHtml(content.value)
  if (!html) {
    uni.showToast({ title: '请填写正文', icon: 'none' })
    return
  }
  submitting.value = true
  try {
    const attachments = []
    for (const p of pending.value) {
      const up = await uploadFile(p.path)
      const hash = up && (up.hash || up.fileHash)
      if (!hash) {
        uni.showToast({ title: '上传未返回 hash', icon: 'none' })
        submitting.value = false
        return
      }
      attachments.push({
        hash,
        fileType: p.fileType,
        originalName: (p.path && p.path.split('/').pop()) || 'file',
        size: up.size != null ? Number(up.size) : 0
      })
    }
    await post('/api/posts', {
      title: title.value.trim(),
      content: html,
      attachments: attachments.length ? attachments : undefined
    })
    uni.showToast({ title: '已发布', icon: 'success' })
    setTimeout(() => {
      uni.navigateBack()
    }, 400)
  } catch (e) {
    uni.showToast({ title: e.message || '失败', icon: 'none' })
  } finally {
    submitting.value = false
  }
}

onShow(() => {
  store.restoreFromStorage()
  if (!store.token) {
    uni.reLaunch({ url: '/pages/login/login' })
  }

})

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

}



.block {

  padding: 28rpx 24rpx;

}



.label {

  display: block;

  font-size: 26rpx;

  color: #475569;

  margin-bottom: 8rpx;

  margin-top: 20rpx;

}



.label:first-child {

  margin-top: 0;

}



.inp {

  width: 100%;

  border: 1rpx solid $border;

  border-radius: 12rpx;

  padding: 20rpx;

  font-size: 28rpx;

  box-sizing: border-box;

  background: #fff;

}



.ta {

  width: 100%;

  min-height: 240rpx;

  border: 1rpx solid $border;

  border-radius: 12rpx;

  padding: 20rpx;

  font-size: 28rpx;

  box-sizing: border-box;

  background: #fff;

}



.row-btns {

  display: flex;

  gap: 16rpx;

  margin-top: 12rpx;

}



.mini {

  background: #eff6ff;

  color: #2563eb;

  border: none;

}



.pending {

  display: flex;

  justify-content: space-between;

  align-items: center;

  padding: 12rpx 0;

  border-bottom: 1rpx solid #f1f5f9;

}



.p-name {

  font-size: 24rpx;

  color: #334155;

  flex: 1;

  min-width: 0;

  word-break: break-all;

}



.p-remove {

  font-size: 24rpx;

  color: #ef4444;

  margin-left: 16rpx;

}



.btn.primary {

  width: 100%;

  margin-top: 32rpx;

  background: linear-gradient(135deg, #3b82f6, #2563eb);

  color: #fff;

  border: none;

  border-radius: 12rpx;

  font-size: 30rpx;

}

</style>

