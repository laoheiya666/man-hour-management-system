import http from './http'

export interface ForumPostAttachment {
  id?: number
  fileHash?: string
  fileType?: string
  objectKey?: string
  originalName?: string
  url?: string
  contentType?: string | null
  fileSize?: number
}

export interface ForumPost {
  id: number
  title: string
  content: string
  userId?: number
  /** 作者用户名 */
  authorName?: string
  likes?: number
  favorites?: number
  commentCount?: number
  hotScore?: number
  createdAt?: string
  postAttachments?: ForumPostAttachment[]
  liked?: boolean
  favorited?: boolean
}

export interface ForumComment {
  id: number
  postId?: number
  parentId?: number | null
  userId?: number
  content: string
  createdAt?: string
  authorName?: string | null
  levelLabel?: string | null
  authorAvatar?: string | null
}

export async function listHotPosts(limit = 8) {
  const { data } = await http.get<ForumPost[]>('/api/posts/hot', { params: { limit } })
  return data ?? []
}

export async function listPosts(params: {
  page?: number
  size?: number
  keyword?: string
  mine?: boolean
}) {
  const { data } = await http.get<{
    content?: ForumPost[]
    records?: ForumPost[]
    total?: number
  }>('/api/posts', { params })
  return data
}

export async function getPost(id: number) {
  const { data } = await http.get<ForumPost>(`/api/posts/${id}`)
  return data
}

export async function createPost(body: {
  title: string
  content: string
  attachments?: { hash: string; fileType: 'FILE' | 'VIDEO'; originalName?: string; size?: number }[]
}) {
  const { data } = await http.post<ForumPost>('/api/posts', body)
  return data
}

/** 管理员或发帖人本人可更新 */
export async function updatePost(
  id: number,
  body: {
    title?: string
    content?: string
    attachments?: { hash: string; fileType: 'FILE' | 'VIDEO'; originalName?: string; size?: number }[]
  }
) {
  const { data } = await http.put<ForumPost>(`/api/posts/${id}`, body)
  return data
}

/** @deprecated 请使用 updatePost */
export const adminUpdatePost = updatePost

/** 管理员或发帖人本人可删除 */
export async function deletePost(id: number) {
  await http.delete(`/api/posts/${id}`)
}

/** @deprecated 请使用 deletePost */
export const adminDeletePost = deletePost

/** 评论框随机占位文案（系统设置可配） */
export async function listCommentPlaceholders() {
  const { data } = await http.get<string[]>('/api/posts/comment-placeholders')
  return data ?? []
}

export async function listComments(postId: number) {
  const { data } = await http.get<ForumComment[]>(`/api/posts/${postId}/comments`)
  return data
}

export async function addComment(postId: number, body: { content: string; parentId?: number | null }) {
  const { data } = await http.post<ForumComment>(`/api/posts/${postId}/comments`, body)
  return data
}

export async function adminUpdateComment(postId: number, commentId: number, body: { content: string }) {
  const { data } = await http.put<ForumComment>(`/api/posts/${postId}/comments/${commentId}`, body)
  return data
}

/** 发帖人或管理员可删（服务端：含子追评一并删除） */
export async function deleteComment(postId: number, commentId: number) {
  await http.delete(`/api/posts/${postId}/comments/${commentId}`)
}

/** @deprecated 使用 deleteComment */
export const adminDeleteComment = deleteComment

export async function likePost(postId: number) {
  const { data } = await http.post<{ liked: boolean; likes: number }>(`/api/posts/${postId}/like`)
  return data
}

export async function unlikePost(postId: number) {
  const { data } = await http.delete<{ liked: boolean; likes: number }>(`/api/posts/${postId}/like`)
  return data
}

export async function getLikeStatus(postId: number) {
  const { data } = await http.get<{ liked: boolean; likes: number }>(`/api/posts/${postId}/like-status`)
  return data
}

export async function favoritePost(postId: number) {
  const { data } = await http.post<{ favorited: boolean; favorites: number }>(`/api/posts/${postId}/favorite`)
  return data
}

export async function unfavoritePost(postId: number) {
  const { data } = await http.delete<{ favorited: boolean; favorites: number }>(`/api/posts/${postId}/favorite`)
  return data
}

export async function getFavoriteStatus(postId: number) {
  const { data } = await http.get<{ favorited: boolean; favorites: number }>(`/api/posts/${postId}/favorite-status`)
  return data
}

export async function listMyFavorites(params: {
  page?: number
  size?: number
  keyword?: string
}) {
  const { data } = await http.get<{
    content?: ForumPost[]
    records?: ForumPost[]
    total?: number
  }>('/api/posts/favorites/mine', { params })
  return data
}
