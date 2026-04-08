<template>
  <view class="page">
    <view class="toolbar card">
      <text class="hint">共 {{ total }} 条帖子</text>
      <view class="row">
        <text class="mine-label">仅我的</text>
        <switch :checked="mineOnly" color="#2563eb" @change="onMineChange" />
        <button class="mini primary" size="mini" @click="goCompose">发帖</button>
      </view>
    </view>

    <view
      v-for="row in rows"
      :key="row.id"
      class="card item"
      @click="goDetail(row)"
    >
      <text class="title">{{ row.title }}</text>
      <view class="meta">
        <text class="meta-t">#{{ row.userId ?? '—' }}</text>
        <text class="meta-t">赞 {{ row.likes ?? 0 }}</text>
        <text class="meta-t">评 {{ row.commentCount ?? 0 }}</text>
        <text class="meta-t time">{{ fmtTime(row.createdAt) }}</text>
      </view>
    </view>

    <view v-if="!rows.length && !loading" class="card empty">暂无帖子</view>
    <view v-if="loading && !rows.length" class="card empty">加载中…</view>

    <view v-if="rows.length && rows.length < total" class="more-wrap">
      <button class="more" :loading="loading" @click="loadMore">加载更多</button>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow, onPullDownRefresh } from '@dcloudio/uni-app'
import { get } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = 10
const loading = ref(false)
const mineOnly = ref(false)
const store = useUserStore()

function fmtTime(v) {
  if (v == null) return ''
  if (typeof v === 'string') {
    const s = v.replace('T', ' ')
    return s.length > 19 ? s.slice(0, 19) : s
  }
  return String(v)
}

async function load(reset) {
  store.restoreFromStorage()
  if (!store.token) {
    uni.reLaunch({ url: '/pages/login/login' })
    return
  }
  if (reset) {
    page.value = 1
  }
  loading.value = true
  try {
    const res = await get('/api/posts', {
      page: page.value,
      size,
      mine: mineOnly.value ? true : undefined
    })
    const list = res.records || res.content || []
    total.value = Number(res.total != null ? res.total : 0)
    if (reset) {
      rows.value = list
    } else {
      rows.value = rows.value.concat(list)
    }
  } catch (e) {
    uni.showToast({ title: e.message || '加载失败', icon: 'none' })
    if (reset) rows.value = []
  } finally {
    loading.value = false
    uni.stopPullDownRefresh()
  }
}

function loadMore() {
  if (loading.value || rows.value.length >= total.value) return
  page.value += 1
  load(false)
}

function goDetail(row) {
  uni.navigateTo({ url: `/pages/forum-detail/forum-detail?id=${row.id}` })
}

function goCompose() {
  uni.navigateTo({ url: '/pages/forum-compose/forum-compose' })
}

function onMineChange(e) {
  mineOnly.value = !!(e.detail && e.detail.value)
  load(true)
}

onShow(() => {
  load(true)
})

onPullDownRefresh(() => {
  load(true)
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

.toolbar {
  padding: 24rpx;
  margin-bottom: 20rpx;
}

.hint {
  display: block;
  font-size: 24rpx;
  color: $muted;
  margin-bottom: 16rpx;
}

.row {
  display: flex;
  align-items: center;
  gap: 16rpx;
}

.mine-label {
  font-size: 26rpx;
  color: #334155;
}

.mini.primary {
  margin-left: auto;
  background: linear-gradient(135deg, #3b82f6, #2563eb);
  color: #fff;
  border: none;
}

.item {
  padding: 28rpx 24rpx;
  margin-bottom: 20rpx;
}

.title {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 12rpx;
  line-height: 1.35;
}

.meta {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
}

.meta-t {
  font-size: 24rpx;
  color: #64748b;
}

.meta-t.time {
  margin-left: auto;
}

.empty {
  padding: 48rpx;
  text-align: center;
  color: $muted;
}

.more-wrap {
  padding: 24rpx 0 48rpx;
}

.more {
  background: #fff;
  color: $accent;
  border: 1rpx solid $border;
  border-radius: 12rpx;
  font-size: 28rpx;
}
</style>
