<script setup>
import { onLaunch } from '@dcloudio/uni-app'
import { useUserStore } from '@/stores/user'
import { get } from '@/utils/request'

onLaunch(async () => {
  const store = useUserStore()
  store.restoreFromStorage()
  if (!store.token) {
    return
  }
  try {
    if (!store.user?.id) {
      await store.fetchMe()
    }
  } catch (_) {
    store.logout()
    return
  }
  try {
    const check = await get('/api/announcements/mandatory-check')
    if (check && check.mustRead) {
      uni.reLaunch({ url: '/pages/mandatory/mandatory' })
      return
    }
  } catch (_) {}
  uni.reLaunch({ url: '/pages/home/home' })
})
</script>

<style lang="scss">
@import './uni.scss';

page {
  background-color: $page-bg;
  color: #1e293b;
  font-family: -apple-system, BlinkMacSystemFont, 'Segoe UI', Roboto, 'Helvetica Neue', Arial, sans-serif;
  font-size: 28rpx;
}
</style>
