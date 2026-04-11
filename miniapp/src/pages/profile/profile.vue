<template>
  <view class="page">
    <view class="card header">
      <view class="avatar">{{ initials }}</view>
      <view class="info">
        <text class="name">{{ me.displayName || me.username || '—' }}</text>
        <text class="sub">角色：{{ roleLabel(me.role) }}</text>
        <text class="sub">等级分：{{ me.levelScore ?? '—' }} · {{ me.levelLabel || '—' }}</text>
      </view>
    </view>

    <view v-if="!store.isLoggedIn" class="card">
      <button class="btn" type="primary" @click="goLogin">去登录</button>
    </view>

    <view v-else class="card muted">
      <text class="line">登录后信息来自 GET /api/users/me</text>
    </view>

    <button class="btn-out" @click="logout">退出</button>
  </view>
</template>

<script setup>
import { computed, ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { get } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const store = useUserStore()
const me = ref({
  username: '',
  displayName: '',
  role: '',
  levelScore: null,
  levelLabel: ''
})

const initials = computed(() => {
  const n = me.value.displayName || me.value.username || store.displayName || '员'
  return String(n).slice(0, 1)
})

function roleLabel(r) {
  if (r === 'ADMIN') return '管理员'
  if (r === 'USER') return '员工'
  return r || '—'
}

function goLogin() {
  uni.reLaunch({ url: '/pages/login/login' })
}

async function load() {
  store.restoreFromStorage()
  if (!store.token) {
    me.value = { username: '', displayName: '', role: '', levelScore: null, levelLabel: '' }
    return
  }
  try {
    const data = await get('/api/users/me')
    me.value = data
    store.setUser({ ...(store.user || {}), ...data })
  } catch (e) {
    uni.showToast({ title: e.message || '加载失败', icon: 'none' })
  }
}

function logout() {
  store.logout()
  me.value = { username: '', displayName: '', role: '', levelScore: null, levelLabel: '' }
  uni.reLaunch({ url: '/pages/login/login' })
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
  margin-bottom: 24rpx;
  padding: 28rpx;
}

.header {
  display: flex;
  align-items: flex-start;
}

.avatar {
  width: 96rpx;
  height: 96rpx;
  border-radius: 20rpx;
  background: linear-gradient(145deg, #e2e8f0, #f8fafc);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 40rpx;
  font-weight: 700;
  color: #0f172a;
  margin-right: 24rpx;
  flex-shrink: 0;
}

.info {
  flex: 1;
}

.name {
  display: block;
  font-size: 34rpx;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 8rpx;
}

.sub {
  display: block;
  font-size: 24rpx;
  color: $muted;
  margin-top: 6rpx;
}

.muted .line {
  font-size: 24rpx;
  color: $muted;
}

.btn {
  background: #0f172a !important;
  border-radius: 12rpx !important;
}

.btn-out {
  margin-top: 8rpx;
  background: #fff;
  color: #b91c1c;
  border: 1rpx solid #fecaca;
  border-radius: 12rpx;
}
</style>
