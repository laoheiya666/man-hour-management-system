<template>
  <view class="page">
    <view class="hint card">请阅读以下必读公告并点击「已读」。</view>
    <view v-for="item in list" :key="item.id" class="card ann">
      <text class="t">{{ item.title }}</text>
      <text class="c">{{ item.content }}</text>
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

.read {
  background: #0f172a;
  color: #fff;
}

.empty {
  text-align: center;
  color: $muted;
}
</style>
