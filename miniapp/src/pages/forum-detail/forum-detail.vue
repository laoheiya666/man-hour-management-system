<template>
  <view class="page">
    <view v-if="post" class="card block">
      <text class="post-title">{{ post.title }}</text>
      <text class="sub">#{{ post.userId ?? '—' }} · {{ fmtTime(post.createdAt) }}</text>
      <rich-text class="rich" :nodes="post.content || ''" />
    </view>

    <view v-if="post && (post.postAttachments || []).length" class="card block">
      <text class="section-title">附件</text>
      <view v-for="f in post.postAttachments" :key="f.id + '-' + (f.fileHash || '')" class="attach-row">
        <view class="attach-meta">
          <text class="attach-type">{{ f.fileType || 'FILE' }}</text>
          <text class="attach-name">{{ f.originalName || '未命名' }}</text>
        </view>
        <button class="mini ghost" size="mini" @click.stop="copyAttachUrl(f)">复制链接</button>
      </view>
    </view>

    <view v-if="post" class="actions">
      <button class="btn ghost" :loading="busy === 'like'" @click="doLike">点赞</button>
    </view>

    <view v-if="post" class="card block">
      <text class="section-title">评论</text>
      <view v-for="c in comments" :key="c.id" class="comment" :class="{ nested: c.parentId }">
        <text class="c-head">#{{ c.userId ?? '—' }} · {{ fmtTime(c.createdAt) }}{{ c.parentId ? ' · 追评' : '' }}</text>
        <rich-text class="rich sm" :nodes="c.content || ''" />
        <button class="mini link" size="mini" @click="startReply(c)">回复层主</button>
      </view>
      <text v-if="replyTarget" class="reply-hint">
        回复评论 #{{ replyTarget.id }}
        <text class="cancel" @click="replyTarget = null"> 取消</text>
      </text>
      <textarea v-model="commentText" class="ta" placeholder="写评论…" />
      <button class="btn primary" :loading="busy === 'comment'" @click="submitComment">发送</button>
    </view>

    <view v-else-if="!loading" class="card empty">帖子不存在</view>
    <view v-if="loading && !post" class="card empty">加载中…</view>
  </view>
</template>

<script setup>
import { ref } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { get, post } from '@/utils/request'
import { useUserStore } from '@/stores/user'
import { API_BASE_URL } from '@/config/env'

const post = ref(null)
const comments = ref([])
const loading = ref(false)
const busy = ref('')
const commentText = ref('')
const replyTarget = ref(null)
const postId = ref(0)
const store = useUserStore()

function fullFileUrl(u) {
  if (!u) return ''
  const s = String(u)
  if (/^https?:\/\//i.test(s)) return s
  const base = String(API_BASE_URL || '').replace(/\/+$/, '')
  const path = s.startsWith('/') ? s : `/${s}`
  return `${base}${path}`
}

function copyAttachUrl(f) {
  const url = fullFileUrl(f && f.url ? f.url : '')
  if (!url) {
    uni.showToast({ title: '无可用链接', icon: 'none' })
    return
  }
  uni.setClipboardData({
    data: url,
    success: () => uni.showToast({ title: '已复制，请在浏览器打开', icon: 'none' })
  })
}

function fmtTime(v) {
  if (v == null) return ''
  if (typeof v === 'string') {
    const s = v.replace('T', ' ')
    return s.length > 19 ? s.slice(0, 19) : s
  }
  return String(v)
}

function toCommentHtml(text) {
  const raw = String(text || '').trim()
  if (!raw) return ''
  const esc = raw
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/\n/g, '<br/>')
  return `<p>${esc}</p>`
}

function startReply(c) {
  replyTarget.value = c
}

async function loadAll() {
  const id = postId.value
  if (!id) {
    post.value = null
    return
  }
  loading.value = true
  try {
    const [p, list] = await Promise.all([get(`/api/posts/${id}`), get(`/api/posts/${id}/comments`)])
    post.value = p || null
    comments.value = Array.isArray(list) ? list : []
  } catch (e) {
    uni.showToast({ title: e.message || '加载失败', icon: 'none' })
    post.value = null
    comments.value = []
  } finally {
    loading.value = false
  }
}

async function doLike() {
  if (!post.value) return
  busy.value = 'like'
  try {
    await post(`/api/posts/${post.value.id}/like`, {})
    uni.showToast({ title: '已点赞', icon: 'success' })
    await loadAll()
  } catch (e) {
    uni.showToast({ title: e.message || '失败', icon: 'none' })
  } finally {
    busy.value = ''
  }
}

async function submitComment() {
  if (!post.value) return
  const html = toCommentHtml(commentText.value)
  if (!html) {
    uni.showToast({ title: '请输入评论', icon: 'none' })
    return
  }
  busy.value = 'comment'
  try {
    await post(`/api/posts/${post.value.id}/comments`, {
      content: html,
      parentId: replyTarget.value?.id ?? undefined
    })
    uni.showToast({ title: '已发送', icon: 'success' })
    commentText.value = ''
    replyTarget.value = null
    await loadAll()
  } catch (e) {
    uni.showToast({ title: e.message || '失败', icon: 'none' })
  } finally {
    busy.value = ''
  }
}

onLoad((q) => {
  store.restoreFromStorage()
  if (!store.token) {
    uni.reLaunch({ url: '/pages/login/login' })
    return
  }
  const id = q && q.id != null ? Number(q.id) : NaN
  postId.value = Number.isFinite(id) && id > 0 ? id : 0
  loadAll()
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
  margin-bottom: 20rpx;
}

.post-title {
  display: block;
  font-size: 32rpx;
  font-weight: 700;
  color: #0f172a;
  margin-bottom: 12rpx;
  line-height: 1.35;
}

.sub {
  display: block;
  font-size: 24rpx;
  color: $muted;
  margin-bottom: 16rpx;
}

.rich {
  font-size: 28rpx;
  color: #334155;
  line-height: 1.5;
}

.rich.sm {
  font-size: 26rpx;
}

.section-title {
  display: block;
  font-size: 28rpx;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 16rpx;
}

.attach-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12rpx 0;
  border-top: 1rpx solid $border;
}

.attach-meta {
  flex: 1;
  min-width: 0;
  margin-right: 16rpx;
}

.attach-type {
  display: block;
  font-size: 22rpx;
  color: $accent;
  margin-bottom: 4rpx;
}

.attach-name {
  font-size: 26rpx;
  color: #475569;
  word-break: break-all;
}

.mini.ghost {
  background: #f1f5f9;
  color: #334155;
  border: none;
  flex-shrink: 0;
}

.actions {
  margin-bottom: 20rpx;
}

.btn {
  width: 100%;
  border-radius: 12rpx;
  font-size: 28rpx;
  margin-bottom: 12rpx;
}

.btn.ghost {
  background: #fff;
  color: $accent;
  border: 1rpx solid $border;
}

.btn.primary {
  background: linear-gradient(135deg, #3b82f6, #2563eb);
  color: #fff;
  border: none;
  margin-top: 16rpx;
}

.comment {
  padding: 16rpx 0;
  border-bottom: 1rpx solid #f1f5f9;
}

.comment.nested {
  margin-left: 24rpx;
  padding-left: 16rpx;
  border-left: 4rpx solid #3b82f6;
}

.c-head {
  display: block;
  font-size: 22rpx;
  color: $muted;
  margin-bottom: 8rpx;
}

.mini.link {
  margin-top: 8rpx;
  background: transparent;
  color: $accent;
  border: none;
  padding: 0;
  font-size: 24rpx;
}

.reply-hint {
  display: block;
  font-size: 24rpx;
  color: #64748b;
  margin: 16rpx 0 8rpx;
}

.cancel {
  color: $accent;
}

.ta {
  width: 100%;
  min-height: 160rpx;
  border: 1rpx solid $border;
  border-radius: 12rpx;
  padding: 16rpx;
  font-size: 28rpx;
  box-sizing: border-box;
  background: #fff;
}

.empty {
  padding: 48rpx;
  text-align: center;
  color: $muted;
}
</style>
