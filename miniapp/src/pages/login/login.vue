<template>
  <view class="page">
    <view class="card hero">
      <text class="title">工时管理</text>
      <text class="sub">员工端登录</text>
    </view>
    <view class="card form">
      <text class="label">用户名</text>
      <input v-model="username" class="input" placeholder="请输入用户名" />
      <text class="label">密码</text>
      <input v-model="password" class="input" password placeholder="请输入密码" />
      <button class="btn" type="primary" :loading="loading" @click="onSubmit">登录</button>
    </view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onShow } from '@dcloudio/uni-app'
import { useUserStore } from '@/stores/user'
import { get } from '@/utils/request'

const username = ref('')
const password = ref('')
const loading = ref(false)
const store = useUserStore()

onShow(() => {
  store.restoreFromStorage()
  if (store.token) {
    uni.reLaunch({ url: '/pages/home/home' })
  }
})

async function onSubmit() {
  if (!username.value.trim() || !password.value) {
    uni.showToast({ title: '请输入账号密码', icon: 'none' })
    return
  }
  loading.value = true
  try {
    await store.login(username.value.trim(), password.value)
    uni.showToast({ title: '登录成功', icon: 'success' })
    try {
      const check = await get('/api/announcements/mandatory-check')
      if (check && check.mustRead) {
        uni.reLaunch({ url: '/pages/mandatory/mandatory' })
        return
      }
    } catch (_) {}
    uni.reLaunch({ url: '/pages/home/home' })
  } catch (e) {
    uni.showToast({ title: e.message || '登录失败', icon: 'none' })
  } finally {
    loading.value = false
  }
}
</script>

<style scoped lang="scss">
@import '@/uni.scss';

.page {
  min-height: 100vh;
  padding: 48rpx 32rpx;
  box-sizing: border-box;
}

.card {
  background: $card-bg;
  border-radius: 16rpx;
  box-shadow: $shadow;
  border: 1rpx solid $border;
  padding: 36rpx;
  margin-bottom: 28rpx;
}

.hero .title {
  display: block;
  font-size: 40rpx;
  font-weight: 700;
  color: $accent;
  margin-bottom: 12rpx;
}

.hero .sub {
  font-size: 26rpx;
  color: $muted;
}

.label {
  display: block;
  font-size: 24rpx;
  color: $muted;
  margin-bottom: 12rpx;
}

.input {
  border: 1rpx solid $border;
  border-radius: 12rpx;
  padding: 20rpx 24rpx;
  margin-bottom: 24rpx;
  font-size: 28rpx;
  background: #f8fafc;
}

.btn {
  margin-top: 16rpx;
  background: #0f172a !important;
  border-radius: 12rpx !important;
}
</style>
