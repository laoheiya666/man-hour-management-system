<template>
  <view class="page">
    <view class="tabs card">
      <view
        v-for="t in tabList"
        :key="t.key"
        class="tab"
        :class="{ active: tab === t.key }"
        @click="setTab(t.key)"
      >
        <text class="tab-t">{{ t.label }}</text>
        <view v-if="badgeFor(t.key) > 0" class="badge">
          <text class="badge-n">{{ badgeFor(t.key) > 99 ? '99+' : badgeFor(t.key) }}</text>
        </view>
      </view>
    </view>

    <view
      v-for="n in items"
      :key="n.id"
      class="card item"
      :class="{ unread: !n.read }"
      @click="onItemTap(n)"
    >
      <view class="dot" />
      <view class="body">
        <text class="item-title">{{ n.title }}</text>
        <text class="item-content">{{ n.content }}</text>
        <text class="item-time">{{ fmtTime(n.createdAt) }}</text>
      </view>
    </view>
    <view v-if="!items.length && !loading" class="card empty">暂无通知</view>
    <view v-if="loading" class="card empty">加载中…</view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { get, post } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const items = ref([])
const loading = ref(false)
const store = useUserStore()
const tab = ref('task')
const badges = ref({ task: 0, forum: 0, other: 0 })

const tabList = [
  { key: 'task', label: '任务' },
  { key: 'forum', label: '论坛' },
  { key: 'other', label: '其它' }
]

function badgeFor(key) {
  const b = badges.value[key]
  return typeof b === 'number' ? b : 0
}

function fmtTime(v) {
  if (v == null) return ''
  if (typeof v === 'string') {
    const s = v.replace('T', ' ')
    return s.length > 16 ? s.slice(0, 16) : s
  }
  return String(v)
}

async function loadBadges() {
  try {
    const b = await get('/api/notifications/unread-by-tab')
    badges.value = {
      task: Number(b.task || 0),
      forum: Number(b.forum || 0),
      other: Number(b.other || 0)
    }
  } catch {
    badges.value = { task: 0, forum: 0, other: 0 }
  }
}

async function load() {
  store.restoreFromStorage()
  if (!store.token) {
    uni.reLaunch({ url: '/pages/login/login' })
    return
  }
  loading.value = true
  try {
    await loadBadges()
    const res = await get('/api/notifications', { page: 1, size: 50, tab: tab.value })
    items.value = res.records || res.content || []
  } catch (e) {
    uni.showToast({ title: e.message || '加载失败', icon: 'none' })
    items.value = []
  } finally {
    loading.value = false
  }
}

function setTab(k) {
  tab.value = k
  load()
}

const TASK_LINK_TYPES = new Set([
  'TASK_ASSIGNED',
  'TASK_UPDATED',
  'TASK_WITHDRAWN',
  'TASK_REMIND',
  'TASK_FILE',
  'TASK_DONE',
  'TASK_BACK',
  'TASK'
])

const FORUM_LINK_TYPES = new Set(['FORUM_COMMENT', 'FORUM_REPLY', 'FORUM_LIKE'])

function pathFor(n) {
  if (n.refId == null || !n.type) return null
  const id = n.refId
  if (TASK_LINK_TYPES.has(n.type)) {
    return `/pages/task-detail/task-detail?id=${id}`
  }
  if (FORUM_LINK_TYPES.has(n.type)) {
    return `/pages/forum-detail/forum-detail?id=${id}`
  }
  if (n.type === 'WH_ADJUST') {
    return `/pages/submit/submit?adjustment=${id}`
  }
  return null
}

async function onItemTap(n) {
  if (!n.read) {
    try {
      await post(`/api/notifications/${n.id}/read`, {})
      n.read = true
      await loadBadges()
    } catch (e) {
      uni.showToast({ title: e.message || '操作失败', icon: 'none' })
      return
    }
  }
  const p = pathFor(n)
  if (p) {
    uni.navigateTo({ url: p })
  }
}

onShow(() => {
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
}

.tabs {
  display: flex;
  padding: 12rpx;
  margin-bottom: 20rpx;
  gap: 8rpx;
}

.tab {
  flex: 1;
  position: relative;
  text-align: center;
  padding: 20rpx 8rpx;
  border-radius: 12rpx;
  background: #f8fafc;
}

.tab.active {
  background: linear-gradient(135deg, #dbeafe, #e0e7ff);
  border: 1rpx solid #93c5fd;
}

.tab-t {
  font-size: 26rpx;
  color: #475569;
}

.tab.active .tab-t {
  color: #1d4ed8;
  font-weight: 600;
}

.badge {
  position: absolute;
  top: 4rpx;
  right: 8rpx;
  min-width: 28rpx;
  height: 28rpx;
  padding: 0 6rpx;
  border-radius: 20rpx;
  background: #ef4444;
  align-items: center;
  justify-content: center;
  display: flex;
}

.badge-n {
  font-size: 18rpx;
  color: #fff;
  line-height: 1;
}

.item {
  display: flex;
  padding: 28rpx 24rpx;
  margin-bottom: 20rpx;
  align-items: flex-start;
}

.item.unread {
  border-color: #93c5fd;
  background: #eff6ff;
}

.dot {
  width: 16rpx;
  height: 16rpx;
  border-radius: 50%;
  background: #3b82f6;
  margin-top: 10rpx;
  margin-right: 20rpx;
  flex-shrink: 0;
}

.item.unread .dot {
  background: #2563eb;
}

.body {
  flex: 1;
}

.item-title {
  display: block;
  font-size: 28rpx;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 8rpx;
}

.item-content {
  display: block;
  font-size: 26rpx;
  color: #475569;
  margin-bottom: 8rpx;
  line-height: 1.4;
}

.item-time {
  font-size: 24rpx;
  color: $muted;
}

.empty {
  padding: 48rpx;
  text-align: center;
  color: $muted;
}
</style>
