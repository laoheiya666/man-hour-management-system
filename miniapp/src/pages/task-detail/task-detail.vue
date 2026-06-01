<template>
  <view class="page">
    <view v-if="task" class="card block">
      <text class="label">任务</text>
      <text class="value">{{ task.title }}</text>
      <text class="label">状态</text>
      <text class="value sm">{{ statusLabel(task.status) }}</text>
      <text class="label">我的序号</text>
      <text class="value sm">{{ task.employeeTaskSeq ?? '—' }}</text>
      <text class="label">项目</text>
      <text class="value sm">{{ task.projectName || '—' }}</text>
      <text v-if="task.stdWorkHour != null && task.stdWorkHour !== ''" class="label">初次工时（分配时）</text>
      <text v-if="task.stdWorkHour != null && task.stdWorkHour !== ''" class="value sm">{{ task.stdWorkHour }} 小时</text>
      <text v-if="task.submitDeadline" class="label">提交截止</text>
      <text v-if="task.submitDeadline" class="desc">{{ fmtTime(task.submitDeadline) }}</text>
      <text v-if="showSeparateReworkDeadline" class="label">返工截止</text>
      <text v-if="showSeparateReworkDeadline" class="desc">{{ fmtTime(task.reworkDeadline) }}</text>
      <text class="label">返工轮次</text>
      <text class="desc">{{ task.reworkRound ?? 0 }}</text>
      <text class="label">延期已用</text>
      <text class="desc">{{ task.delayCount ?? 0 }} / 2</text>
      <text class="label">驳回申请次数</text>
      <text class="desc">{{ task.rejectApplyCount ?? 0 }}</text>
    </view>
    <view v-else-if="!loading" class="card block">
      <text class="desc">未找到任务</text>
    </view>

    <view v-if="task" class="actions">
      <button
        v-if="task.status === 'PENDING_ACCEPT'"
        class="btn"
        type="primary"
        :loading="busy === 'accept'"
        @click="doAccept"
      >
        接受
      </button>
      <button
        v-if="task.status === 'PENDING_ACCEPT'"
        class="btn ghost"
        :loading="busy === 'reject'"
        @click="openReject"
      >
        驳回
      </button>
      <button
        v-if="task.status === 'IN_PROGRESS' || task.status === 'SENT_BACK'"
        class="btn ghost"
        :loading="busy === 'delay'"
        @click="doDelay"
      >
        进行
      </button>
      <button
        v-if="task.status === 'SENT_BACK'"
        class="btn"
        type="primary"
        :loading="busy === 'resume'"
        @click="doResume"
      >
        继续返工
      </button>
    </view>

    <view v-if="task && task.status === 'IN_PROGRESS'" class="card upload">
      <text class="label">交付说明（纯文本）</text>
      <textarea v-model="deliveryPlain" class="area" placeholder="请填写完成情况说明，提交审核（任务级附件已停用）" />
      <button
        class="btn full"
        type="primary"
        :loading="busy === 'submit'"
        @click="doSubmit"
      >
        提交审核
      </button>
    </view>

    <button v-if="task" class="btn link" @click="goSubmit">去提交成果页</button>

    <view v-if="showReject" class="mask" @click.self="showReject = false">
      <view class="modal card" @click.stop>
        <text class="modal-title">驳回原因</text>
        <textarea v-model="rejectReason" class="area" placeholder="请填写原因" />
        <view class="modal-btns">
          <button size="mini" @click="showReject = false">取消</button>
          <button size="mini" type="primary" @click="confirmReject">确定</button>
        </view>
      </view>
    </view>
  </view>
</template>

<script setup>
import { ref, computed } from 'vue'
import { onLoad } from '@dcloudio/uni-app'
import { get, post } from '@/utils/request'
import { useUserStore } from '@/stores/user'

const taskId = ref('')
const task = ref(null)
const loading = ref(true)
const busy = ref('')
const showReject = ref(false)
const deliveryPlain = ref('')
const rejectReason = ref('')
const store = useUserStore()

const showSeparateReworkDeadline = computed(() => {
  const t = task.value
  if (!t?.reworkDeadline) return false
  if (!t.submitDeadline) return true
  const a = String(t.reworkDeadline).replace(/\.\d+$/, '').replace('T', ' ').trim()
  const b = String(t.submitDeadline).replace(/\.\d+$/, '').replace('T', ' ').trim()
  return a !== b
})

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

function fmtTime(v) {
  if (!v) return ''
  const s = typeof v === 'string' ? v.replace('T', ' ') : String(v)
  return s.length > 19 ? s.slice(0, 19) : s
}

async function loadTask() {
  loading.value = true
  task.value = null
  try {
    if (!store.user?.id) await store.fetchMe()
    const id = Number(taskId.value)
    if (!id) {
      task.value = null
      return
    }
    const res = await get(`/api/tasks/${id}`)
    task.value = res || null
  } catch (e) {
    uni.showToast({ title: e.message || '加载失败', icon: 'none' })
  } finally {
    loading.value = false
  }
}

async function doAccept() {
  busy.value = 'accept'
  try {
    await post(`/api/tasks/${taskId.value}/accept`, {})
    uni.showToast({ title: '已接受', icon: 'success' })
    await loadTask()
  } catch (e) {
    uni.showToast({ title: e.message || '失败', icon: 'none' })
  } finally {
    busy.value = ''
  }
}

function openReject() {
  rejectReason.value = ''
  showReject.value = true
}

async function confirmReject() {
  if (!rejectReason.value.trim()) {
    uni.showToast({ title: '请填写原因', icon: 'none' })
    return
  }
  showReject.value = false
  busy.value = 'reject'
  try {
    await post(`/api/tasks/${taskId.value}/reject`, { reason: rejectReason.value.trim() })
    uni.showToast({ title: '已提交驳回', icon: 'success' })
    await loadTask()
  } catch (e) {
    uni.showToast({ title: e.message || '失败', icon: 'none' })
  } finally {
    busy.value = ''
  }
}

async function doDelay() {
  busy.value = 'delay'
  try {
    await post(`/api/tasks/${taskId.value}/delay`, {})
    uni.showToast({ title: '已申请延期，待管理员审批并设定时长', icon: 'success' })
    await loadTask()
  } catch (e) {
    uni.showToast({ title: e.message || '失败', icon: 'none' })
  } finally {
    busy.value = ''
  }
}

function doResume() {
  uni.showModal({
    title: '继续返工',
    content:
      '与「待接受新任务」无关。确定后任务进入「进行中」以便重新交付；开始后管理员将无法在系统里撤销本次打回。',
    confirmText: '继续返工',
    success: (res) => {
      if (res.confirm) void runResume()
    }
  })
}

async function runResume() {
  busy.value = 'resume'
  try {
    await post(`/api/tasks/${taskId.value}/resume`, {})
    uni.showToast({ title: '已继续返工', icon: 'success' })
    await loadTask()
  } catch (e) {
    uni.showToast({ title: e.message || '失败', icon: 'none' })
  } finally {
    busy.value = ''
  }
}

async function doSubmit() {
  busy.value = 'submit'
  try {
    const txt = (deliveryPlain.value || '').trim()
    if (!txt) {
      uni.showToast({ title: '请填写交付说明', icon: 'none' })
      busy.value = ''
      return
    }
    const safe = txt.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
    const html = `<p>${safe.replace(/\n/g, '<br/>')}</p>`
    await post(`/api/tasks/${taskId.value}/submit`, { deliveryHtml: html })
    deliveryPlain.value = ''
    uni.showToast({ title: '已提交审核', icon: 'success' })
    await loadTask()
  } catch (e) {
    uni.showToast({ title: e.message || '提交失败', icon: 'none' })
  } finally {
    busy.value = ''
  }
}

function goSubmit() {
  const q = taskId.value ? `?taskId=${taskId.value}` : ''
  uni.navigateTo({ url: `/pages/submit/submit${q}` })
}

onLoad((query) => {
  store.restoreFromStorage()
  taskId.value = (query && query.id) || ''
  if (!store.token) {
    uni.reLaunch({ url: '/pages/login/login' })
    return
  }
  loadTask()
})
</script>

<style scoped lang="scss">
@import '@/uni.scss';

.page {
  padding: 24rpx;
  min-height: 100vh;
  box-sizing: border-box;
  padding-bottom: 48rpx;
}

.card {
  background: $card-bg;
  border-radius: 16rpx;
  box-shadow: $shadow;
  border: 1rpx solid $border;
  margin-bottom: 24rpx;
  padding: 28rpx 32rpx;
}

.label {
  display: block;
  font-size: 24rpx;
  color: $muted;
  margin-top: 12rpx;
  margin-bottom: 8rpx;
}

.label:first-child {
  margin-top: 0;
}

.value {
  font-size: 32rpx;
  font-weight: 600;
  color: #0f172a;
}

.value.sm {
  font-size: 28rpx;
  font-weight: 500;
}

.desc {
  font-size: 26rpx;
  line-height: 1.5;
  color: #334155;
}

.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 16rpx;
  margin-bottom: 24rpx;
}

.btn {
  flex: 1;
  min-width: 200rpx;
  background: #0f172a !important;
  border-radius: 12rpx !important;
  font-size: 28rpx;
}

.btn.ghost {
  background: #e2e8f0 !important;
  color: #0f172a !important;
}

.btn.full {
  width: 100%;
  margin-top: 20rpx;
}

.btn.link {
  background: transparent !important;
  color: #2563eb !important;
  border: none !important;
}

.upload .row-btns {
  display: flex;
  gap: 16rpx;
  margin: 16rpx 0;
}

.mini {
  background: #e2e8f0;
  color: #0f172a;
}

.mask {
  position: fixed;
  left: 0;
  right: 0;
  top: 0;
  bottom: 0;
  background: rgba(15, 23, 42, 0.45);
  display: flex;
  align-items: center;
  justify-content: center;
  z-index: 100;
  padding: 32rpx;
}

.modal {
  width: 100%;
  max-width: 600rpx;
  padding: 32rpx;
}

.modal-title {
  display: block;
  font-size: 30rpx;
  font-weight: 600;
  margin-bottom: 16rpx;
}

.area {
  width: 100%;
  min-height: 160rpx;
  border: 1rpx solid $border;
  border-radius: 12rpx;
  padding: 16rpx;
  font-size: 26rpx;
  box-sizing: border-box;
}

.modal-btns {
  display: flex;
  justify-content: flex-end;
  gap: 16rpx;
  margin-top: 20rpx;
}

.section-title {
  display: block;
  font-size: 28rpx;
  font-weight: 600;
  color: #0f172a;
  margin-bottom: 8rpx;
}

.section-hint {
  display: block;
  font-size: 24rpx;
  color: $muted;
  line-height: 1.45;
  margin-bottom: 20rpx;
}

.attach-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16rpx;
  padding: 16rpx 0;
  border-top: 1rpx solid $border;
}

.attach-row:first-of-type {
  border-top: none;
  padding-top: 0;
}

.attach-meta {
  flex: 1;
  min-width: 0;
}

.attach-type {
  display: inline-block;
  font-size: 22rpx;
  color: #64748b;
  background: #f1f5f9;
  padding: 4rpx 10rpx;
  border-radius: 8rpx;
  margin-right: 12rpx;
  vertical-align: middle;
}

.attach-name {
  font-size: 26rpx;
  color: #334155;
  word-break: break-all;
}

.mini.ghost {
  flex-shrink: 0;
  background: #e2e8f0 !important;
  color: #0f172a !important;
}
</style>
