<template>
  <view class="page">
    <view v-for="item in list" :key="item.id" class="card row" @click="open(item.id)">
      <view class="row-main">
        <text class="title">{{ item.title }}</text>
        <text class="meta">
          序号 {{ item.employeeTaskSeq ?? '—' }} · {{ item.projectName || '项目' }} · {{ statusLabel(item.status) }}
        </text>
      </view>
      <text class="arrow">›</text>
    </view>
    <view v-if="!list.length && !loading" class="empty card">暂无任务</view>
    <view v-if="loading" class="empty card">加载中…</view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { get } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const list = ref([])
const loading = ref(false)
const store = useUserStore()

const STATUS_LABEL = {
  PENDING_ACCEPT: '待接受',
  REJECT_PENDING: '驳回审批中',
  IN_PROGRESS: '进行中',
  PENDING_REVIEW: '待审核',
  SENT_BACK: '已打回',
  COMPLETED: '已完成',
  CANCELLED: '已取消'
}

function statusLabel(s) {
  return STATUS_LABEL[s] || s || '-'
}

async function load() {
  store.restoreFromStorage()
  if (!store.token) {
    uni.reLaunch({ url: '/pages/login/login' })
    return
  }
  if (!store.user?.id) {
    try {
      await store.fetchMe()
    } catch (e) {
      uni.showToast({ title: e.message || '请先登录', icon: 'none' })
      return
    }
  }
  loading.value = true
  try {
    const res = await get('/api/tasks', {
      page: 1,
      size: 50,
      assigneeId: store.user.id
    })
    list.value = res.records || res.content || []
  } catch (e) {
    uni.showToast({ title: e.message || '加载失败', icon: 'none' })
    list.value = []
  } finally {
    loading.value = false
  }
}

function open(id) {
  uni.navigateTo({ url: `/pages/task-detail/task-detail?id=${id}` })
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
  margin-bottom: 20rpx;
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 28rpx 32rpx;
}

.row-main {
  flex: 1;
}

.title {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 8rpx;
}

.meta {
  font-size: 24rpx;
  color: $muted;
}

.arrow {
  font-size: 44rpx;
  color: #cbd5e1;
  margin-left: 16rpx;
}

.empty {
  padding: 48rpx;
  text-align: center;
  color: $muted;
}
</style>
