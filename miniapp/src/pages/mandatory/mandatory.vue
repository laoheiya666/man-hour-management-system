<template>
  <view class="page">
    <view class="hint card">请阅读以下必读公告并点击「已读」。</view>
    <view v-for="item in list" :key="item.id" class="card ann">
      <text class="t">{{ item.title }}</text>
      <text class="c">{{ item.content }}</text>
      <view v-if="item.attachments && item.attachments.length" class="atts">
        <text class="att-title">附件</text>
        <view v-for="(f, idx) in item.attachments" :key="idx" class="att-row" @click="openAtt(f)">
          <text class="att-name">{{ f.name || '文件' }}</text>
          <text class="att-hint">点击打开/预览</text>
        </view>
      </view>
      <button class="read" size="mini" @click="markRead(item)">已读</button>
    </view>
    <view v-if="!loading && !list.length" class="card empty">暂无必读公告</view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { get, post } from '@/utils/request'
import { useUserStore } from '@/stores/user'
import { API_BASE_URL } from '@/config/env'

const list = ref([])
const loading = ref(true)
const store = useUserStore()

async function load() {
  loading.value = true
  try {
    const res = await get('/api/announcements', { page: 1, size: 100 })
    const records = res.records || res.content || []
    list.value = records.filter((a) => Boolean(a.mandatory))
  } catch (e) {
    uni.showToast({ title: e.message || '加载失败', icon: 'none' })
  } finally {
    loading.value = false
  }
}

function resolveAttUrl(f, forDownload) {
  if (!f) return ''
  if (f.objectKey) {
    const q = [`k=${encodeURIComponent(f.objectKey)}`]
    if (f.name) q.push(`fn=${encodeURIComponent(f.name)}`)
    if (forDownload) q.push('dl=1')
    return `${API_BASE_URL}/api/files/public?${q.join('&')}`
  }
  if (f.url && /^https?:\/\//i.test(f.url)) return f.url
  if (f.url) return `${API_BASE_URL}${f.url.startsWith('/') ? '' : '/'}${f.url}`
  return ''
}

function extOf(name) {
  if (!name || !name.includes('.')) return ''
  return name.split('.').pop().toLowerCase()
}

function openAtt(f) {
  const u = resolveAttUrl(f, false)
  if (!u) {
    uni.showToast({ title: '无有效地址', icon: 'none' })
    return
  }
  const e = extOf(f.name)
  const img = ['png', 'jpg', 'jpeg', 'gif', 'webp', 'bmp'].includes(e)
  if (img) {
    uni.previewImage({ urls: [u], current: u })
    return
  }
  const dlUrl = resolveAttUrl(f, true) || u
  uni.downloadFile({
    url: dlUrl,
    success(res) {
      if (res.statusCode === 200 && res.tempFilePath) {
        uni.openDocument({
          filePath: res.tempFilePath,
          fail() {
            uni.showToast({ title: '无法打开此类型', icon: 'none' })
          },
        })
      }
    },
    fail() {
      uni.setClipboardData({
        data: u,
        success() {
          uni.showToast({ title: '链接已复制，请到浏览器打开', icon: 'none' })
        },
      })
    },
  })
}

async function markRead(item) {
  try {
    await post(`/api/announcements/${item.id}/read`, {})
    uni.showToast({ title: '已记录', icon: 'success' })
    const check = await get('/api/announcements/mandatory-check')
    if (!check.mustRead) {
      uni.reLaunch({ url: '/pages/home/home' })
    } else {
      await load()
    }
  } catch (e) {
    uni.showToast({ title: e.message || '操作失败', icon: 'none' })
  }
}

onShow(() => {
  store.restoreFromStorage()
  if (!store.token) {
    uni.reLaunch({ url: '/pages/login/login' })
    return
  }
  load()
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
  margin-bottom: 20rpx;
  padding: 28rpx;
}

.hint {
  font-size: 26rpx;
  color: #b45309;
  background: #fffbeb;
  border-color: #fde68a;
}

.ann .t {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 12rpx;
}

.ann .c {
  display: block;
  font-size: 26rpx;
  color: #334155;
  line-height: 1.5;
  margin-bottom: 16rpx;
}

.atts {
  margin-bottom: 16rpx;
  padding: 16rpx;
  background: #f8fafc;
  border-radius: 12rpx;
  border: 1rpx solid #e2e8f0;
}
.att-title {
  display: block;
  font-size: 24rpx;
  color: #64748b;
  margin-bottom: 12rpx;
}
.att-row {
  padding: 12rpx 0;
  border-top: 1rpx solid #e2e8f0;
}
.att-row:first-of-type {
  border-top: none;
}
.att-name {
  display: block;
  font-size: 26rpx;
  color: #2563eb;
}
.att-hint {
  display: block;
  font-size: 22rpx;
  color: #94a3b8;
  margin-top: 4rpx;
}

.read {
  background: #0f172a;
  color: #fff;
}

.empty {
  text-align: center;
  color: $muted;
}
</style>
