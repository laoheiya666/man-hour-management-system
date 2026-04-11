import { get, post } from '@/utils/request'

export async function listPendingAdjustments(params = { page: 1, size: 50 }) {
  const res = await get('/api/work-hour-adjustments/pending', params)
  return res.records || res.content || []
}

export async function respondAdjustment(id, confirm, rejectReason, rejectReasonHtml) {
  return post(`/api/work-hour-adjustments/${id}/respond`, {
    confirm,
    rejectReason: rejectReason || undefined,
    rejectReasonHtml: rejectReasonHtml || undefined,
  })
}

export async function withdrawAdjustment(id) {
  return post(`/api/work-hour-adjustments/${id}/withdraw`, {})
}
