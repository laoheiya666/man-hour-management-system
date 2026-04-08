<template>
  <view class="page">
    <view class="hero card">
      <text class="hero-title">工作台</text>
      <text class="hero-sub">工时管理 · 员工端</text>
      <text v-if="nickname" class="hero-name">你好，{{ nickname }}</text>
      <view v-if="isAdminUser && summary" class="stats">
        <text class="stat-line">全站用户 {{ summary.userCount }} · 项目 {{ summary.projectCount }}</text>
        <text class="stat-line">任务 {{ summary.taskCount }} · 已完成 {{ summary.completedTaskCount }}</text>
      </view>
      <text v-else class="task-count">我的任务：{{ taskTotal }} 条</text>
    </view>

    <view class="grid">
      <view class="card tile" @click="go('/pages/tasks/tasks')">
        <text class="tile-title">任务列表</text>
        <text class="tile-desc">查看与处理任务</text>
      </view>
      <view class="card tile" @click="go('/pages/notifications/notifications')">
        <text class="tile-title">通知</text>
        <text class="tile-desc">消息与提醒</text>
      </view>
      <view class="card tile" @click="go('/pages/profile/profile')">
        <text class="tile-title">我的</text>
        <text class="tile-desc">账号与设置</text>
      </view>
      <view class="card tile" @click="go('/pages/submit/submit')">
        <text class="tile-title">提交成果</text>
        <text class="tile-desc">上传文件与视频</text>
      </view>
      <view class="card tile" @click="go('/pages/forum/forum')">
        <text class="tile-title">论坛</text>
        <text class="tile-desc">讨论与附件</text>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { get } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const nickname = ref('')
const taskTotal = ref(0)
const summary = ref(null)
const store = useUserStore()

const isAdminUser = computed(() => store.user?.role === 'ADMIN')

async function load() {
  store.restoreFromStorage()
  if (!store.token) {
    uni.reLaunch({ url: '/pages/login/login' })
    return
  }
  try {
    if (!store.user?.id) {
      await store.fetchMe()
    }
    const me = await get('/api/users/me')
    store.setUser({ ...(store.user || {}), ...me })
    nickname.value = me.displayName || me.username || ''

    const uid = store.user.id
    const tasksRes = await get('/api/tasks', { page: 1, size: 1, assigneeId: uid })
    taskTotal.value = Number(tasksRes.total != null ? tasksRes.total : (tasksRes.records || []).length)

    if (isAdminUser.value) {
      try {
        summary.value = await get('/api/reports/summary')
      } catch (_) {
        summary.value = null
      }
    } else {
      summary.value = null
    }
  } catch (e) {
    uni.showToast({ title: e.message || '加载失败', icon: 'none' })
  }
}

function go(url) {
  uni.navigateTo({ url })
}

onShow(() => {
  load()
})
</script>

<style scoped lang="scss">
@import '@/uni.scss';

.page {
  min-height: 100vh;
  padding: 32rpx;
  box-sizing: border-box;
}

.card {
  background: $card-bg;
  border-radius: 16rpx;
  box-shadow: $shadow;
  border: 1rpx solid $border;
}

.hero {
  padding: 40rpx 36rpx;
  margin-bottom: 28rpx;
  background: linear-gradient(135deg, #ffffff 0%, #f1f5f9 100%);
}

.hero-title {
  display: block;
  font-size: 40rpx;
  font-weight: 700;
  color: $accent;
  margin-bottom: 12rpx;
}

.hero-sub {
  display: block;
  font-size: 26rpx;
  color: $muted;
  margin-bottom: 16rpx;
}

.hero-name {
  display: block;
  font-size: 28rpx;
  color: #334155;
  margin-bottom: 12rpx;
}

.task-count {
  font-size: 28rpx;
  color: #0f172a;
  font-weight: 600;
}

.stats {
  margin-top: 8rpx;
}

.stat-line {
  display: block;
  font-size: 24rpx;
  color: #475569;
  margin-top: 6rpx;
}

.grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 24rpx;
}

.tile {
  padding: 32rpx 28rpx;
}

.tile-title {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 8rpx;
}

.tile-desc {
  font-size: 24rpx;
  color: $muted;
}
</style>
