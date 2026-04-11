package com.workhours.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.BusinessException;
import com.workhours.common.R;
import com.workhours.constant.Roles;
import com.workhours.entity.Comment;
import com.workhours.entity.FileStorageDedup;
import com.workhours.entity.Post;
import com.workhours.entity.PostFile;
import com.workhours.entity.User;
import com.workhours.mapper.CommentMapper;
import com.workhours.mapper.FileStorageDedupMapper;
import com.workhours.mapper.PostFavoriteMapper;
import com.workhours.mapper.PostFileMapper;
import com.workhours.mapper.PostLikeMapper;
import com.workhours.mapper.PostMapper;
import com.workhours.mapper.PostViewMapper;
import com.workhours.mapper.UserMapper;
import com.workhours.service.FileStorageService;
import com.workhours.service.LevelTierService;
import com.workhours.service.NotificationService;
import com.workhours.service.SystemSettingService;
import com.workhours.util.CurrentUser;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping({"/api/posts", "/api/forum/posts"})
@RequiredArgsConstructor
public class ForumController {

    private final PostMapper postMapper;
    private final PostFileMapper postFileMapper;
    private final FileStorageDedupMapper fileStorageDedupMapper;
    private final FileStorageService fileStorageService;
    private final CommentMapper commentMapper;
    private final PostLikeMapper postLikeMapper;
    private final PostFavoriteMapper postFavoriteMapper;
    private final PostViewMapper postViewMapper;
    private final NotificationService notificationService;
    private final UserMapper userMapper;
    private final LevelTierService levelTierService;
    private final SystemSettingService systemSettingService;

    /** 论坛评论框随机占位文案（员工/管理员发帖详情页，值在「系统设置」中配置） */
    @GetMapping("/comment-placeholders")
    public R<List<String>> commentPlaceholders() {
        return R.ok(systemSettingService.getForumCommentPlaceholders());
    }

    @GetMapping("/hot")
    public R<List<Map<String, Object>>> hot(@RequestParam(defaultValue = "8") int limit) {
        Long uid = CurrentUser.id();
        List<Post> all = postMapper.selectList(
                new LambdaQueryWrapper<Post>().orderByDesc(Post::getId).last("LIMIT 80"));
        Map<Long, String> authorNames =
                batchAuthorNames(all.stream().map(Post::getUserId).filter(Objects::nonNull).collect(Collectors.toSet()));
        List<Map<String, Object>> scored = all.stream().map(p -> {
            Map<String, Object> m = postVo(p, uid, authorNames);
            long c = commentMapper.selectCount(new LambdaQueryWrapper<Comment>().eq(Comment::getPostId, p.getId()));
            m.put("commentCount", c);
            long likes = ((Number) m.getOrDefault("likes", 0)).longValue();
            long score = likes * 2 + c * 3;
            m.put("hotScore", score);
            return m;
        }).sorted(Comparator.comparingLong((Map<String, Object> x) -> ((Number) x.get("hotScore")).longValue()).reversed())
                .limit(Math.min(30, Math.max(1, limit)))
                .collect(Collectors.toList());
        return R.ok(scored);
    }

    @GetMapping
    public R<Map<String, Object>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "false") boolean mine
    ) {
        Long uid = CurrentUser.id();
        LambdaQueryWrapper<Post> q = new LambdaQueryWrapper<>();
        if (mine) {
            q.eq(Post::getUserId, uid);
        }
        if (keyword != null && !keyword.isBlank()) {
            q.and(w -> w.like(Post::getTitle, keyword).or().like(Post::getContent, keyword));
        }
        q.orderByDesc(Post::getId);
        Page<Post> p = postMapper.selectPage(new Page<>(page, size), q);
        Map<Long, String> authorNames = batchAuthorNames(
                p.getRecords().stream().map(Post::getUserId).filter(Objects::nonNull).collect(Collectors.toSet()));
        Map<String, Object> res = new HashMap<>();
        res.put("records", p.getRecords().stream().map(x -> postVo(x, uid, authorNames)).collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> getOne(@PathVariable Long id) {
        Post po = postMapper.selectById(id);
        if (po == null) {
            return R.fail("帖子不存在");
        }
        Long uid = CurrentUser.id();
        postViewMapper.touch(uid, id);
        return R.ok(postVo(po, uid, null));
    }

    @PostMapping
    public R<Map<String, Object>> create(@RequestBody PostBody body) {
        Post p = new Post();
        p.setUserId(CurrentUser.id());
        p.setTitle(body.getTitle());
        p.setContent(body.getContent());
        postMapper.insert(p);
        if (body.getAttachments() != null && !body.getAttachments().isEmpty()) {
            replacePostAttachments(p.getId(), body.getAttachments());
        }
        return R.ok(postVo(postMapper.selectById(p.getId()), CurrentUser.id(), null));
    }

    @PutMapping("/{id}")
    public R<Map<String, Object>> updatePost(@PathVariable Long id, @RequestBody PostBody body) {
        Post p = postMapper.selectById(id);
        if (p == null) {
            return R.fail("帖子不存在");
        }
        assertAdminOrAuthor(p);
        if (body.getTitle() != null) {
            p.setTitle(body.getTitle());
        }
        if (body.getContent() != null) {
            p.setContent(body.getContent());
        }
        postMapper.updateById(p);
        if (body.getAttachments() != null) {
            replacePostAttachments(id, body.getAttachments());
        }
        return R.ok(postVo(postMapper.selectById(id), CurrentUser.id(), null));
    }

    @DeleteMapping("/{id}")
    public R<Void> deletePost(@PathVariable Long id) {
        Post p = postMapper.selectById(id);
        if (p == null) {
            return R.fail("帖子不存在");
        }
        assertAdminOrAuthor(p);
        postFileMapper.delete(new LambdaQueryWrapper<PostFile>().eq(PostFile::getPostId, id));
        commentMapper.delete(new LambdaQueryWrapper<Comment>().eq(Comment::getPostId, id));
        postLikeMapper.deleteByPostId(id);
        postFavoriteMapper.deleteByPostId(id);
        postViewMapper.deleteByPostId(id);
        postMapper.deleteById(id);
        return R.ok();
    }

    @GetMapping("/{id}/comments")
    public R<List<Map<String, Object>>> comments(@PathVariable Long id) {
        List<Comment> list = commentMapper.selectList(
                new LambdaQueryWrapper<Comment>().eq(Comment::getPostId, id).orderByAsc(Comment::getId));
        java.util.Set<Long> uids = list.stream().map(Comment::getUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, User> userMap = batchUsers(uids);
        return R.ok(list.stream().map(c -> commentVo(c, userMap)).collect(Collectors.toList()));
    }

    @PostMapping("/{id}/comments")
    public R<Map<String, Object>> addComment(@PathVariable Long id, @RequestBody CommentBody body) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            return R.fail("帖子不存在");
        }
        Long uid = CurrentUser.id();
        Comment c = new Comment();
        c.setPostId(id);
        c.setUserId(uid);
        c.setContent(body.getContent());
        c.setParentId(body.getParentId());
        commentMapper.insert(c);

        if (!post.getUserId().equals(uid)) {
            if (body.getParentId() == null) {
                notificationService.notifyUser(
                        post.getUserId(), "论坛评论", "您的帖子收到新评论", "FORUM_COMMENT", id);
            }
        }
        if (body.getParentId() != null) {
            Comment parent = commentMapper.selectById(body.getParentId());
            if (parent != null && parent.getUserId() != null && !parent.getUserId().equals(uid)) {
                notificationService.notifyUser(
                        parent.getUserId(), "论坛追评", "有人回复了您的评论", "FORUM_REPLY", id);
            }
            if (!post.getUserId().equals(uid) && (parent == null || !post.getUserId().equals(parent.getUserId()))) {
                notificationService.notifyUser(
                        post.getUserId(), "论坛追评", "您的帖子下有人追评", "FORUM_COMMENT", id);
            }
        }

        Comment saved = commentMapper.selectById(c.getId());
        return R.ok(commentVo(saved));
    }

    @PutMapping("/{postId}/comments/{commentId}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> adminUpdateComment(
            @PathVariable Long postId, @PathVariable Long commentId, @RequestBody CommentBody body) {
        Comment c = commentMapper.selectById(commentId);
        if (c == null || !postId.equals(c.getPostId())) {
            return R.fail("评论不存在");
        }
        c.setContent(body.getContent());
        commentMapper.updateById(c);
        Comment updated = commentMapper.selectById(commentId);
        return R.ok(commentVo(updated, batchUsers(updated.getUserId() != null ? Set.of(updated.getUserId()) : Set.of())));
    }

    @DeleteMapping("/{postId}/comments/{commentId}")
    public R<Void> deleteComment(@PathVariable Long postId, @PathVariable Long commentId) {
        Comment c = commentMapper.selectById(commentId);
        if (c == null || !postId.equals(c.getPostId())) {
            return R.fail("评论不存在");
        }
        Post post = postMapper.selectById(postId);
        if (post == null) {
            return R.fail("帖子不存在");
        }
        Long uid = CurrentUser.id();
        User me = userMapper.selectById(uid);
        boolean admin = me != null && Roles.ADMIN.equals(me.getRole());
        boolean commentAuthor = c.getUserId() != null && c.getUserId().equals(uid);
        boolean postAuthor = post.getUserId() != null && post.getUserId().equals(uid);
        if (!admin && !commentAuthor && !postAuthor) {
            return R.fail("无权删除");
        }
        deleteCommentSubtree(postId, commentId);
        return R.ok();
    }

    @PostMapping("/{id}/like")
    public R<Map<String, Object>> like(@PathVariable Long id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            return R.fail("帖子不存在");
        }
        Long uid = CurrentUser.id();
        int n = postLikeMapper.insertIgnore(id, uid);
        boolean liked = n > 0;
        if (liked && post.getUserId() != null && !post.getUserId().equals(uid)) {
            notificationService.notifyUser(
                    post.getUserId(), "论坛点赞", "您的帖子收到点赞", "FORUM_LIKE", id);
        }
        Map<String, Object> m = new HashMap<>();
        m.put("liked", liked);
        m.put("likes", postLikeMapper.countByPost(id));
        return R.ok(m);
    }

    @DeleteMapping("/{id}/like")
    public R<Map<String, Object>> unlike(@PathVariable Long id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            return R.fail("帖子不存在");
        }
        Long uid = CurrentUser.id();
        postLikeMapper.delete(id, uid);
        Map<String, Object> m = new HashMap<>();
        m.put("liked", false);
        m.put("likes", postLikeMapper.countByPost(id));
        return R.ok(m);
    }

    @GetMapping("/{id}/like-status")
    public R<Map<String, Object>> likeStatus(@PathVariable Long id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            return R.fail("帖子不存在");
        }
        Long uid = CurrentUser.id();
        long count = postLikeMapper.countByPost(id);
        int myLike = postLikeMapper.countByPostAndUser(id, uid);
        Map<String, Object> m = new HashMap<>();
        m.put("liked", myLike > 0);
        m.put("likes", count);
        return R.ok(m);
    }

    @PostMapping("/{id}/favorite")
    public R<Map<String, Object>> favorite(@PathVariable Long id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            return R.fail("帖子不存在");
        }
        Long uid = CurrentUser.id();
        int n = postFavoriteMapper.insertIgnore(id, uid);
        Map<String, Object> m = new HashMap<>();
        m.put("favorited", n > 0);
        m.put("favorites", postFavoriteMapper.countByPost(id));
        return R.ok(m);
    }

    @DeleteMapping("/{id}/favorite")
    public R<Map<String, Object>> unfavorite(@PathVariable Long id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            return R.fail("帖子不存在");
        }
        Long uid = CurrentUser.id();
        postFavoriteMapper.delete(id, uid);
        Map<String, Object> m = new HashMap<>();
        m.put("favorited", false);
        m.put("favorites", postFavoriteMapper.countByPost(id));
        return R.ok(m);
    }

    @GetMapping("/{id}/favorite-status")
    public R<Map<String, Object>> favoriteStatus(@PathVariable Long id) {
        Post post = postMapper.selectById(id);
        if (post == null) {
            return R.fail("帖子不存在");
        }
        Long uid = CurrentUser.id();
        long count = postFavoriteMapper.countByPost(id);
        int myFav = postFavoriteMapper.countByPostAndUser(id, uid);
        Map<String, Object> m = new HashMap<>();
        m.put("favorited", myFav > 0);
        m.put("favorites", count);
        return R.ok(m);
    }

    @GetMapping("/favorites/mine")
    public R<Map<String, Object>> listMyFavorites(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String keyword
    ) {
        Long uid = CurrentUser.id();
        java.util.List<Long> ids = postFavoriteMapper.listPostIdsByUser(uid);
        if (ids.isEmpty()) {
            Map<String, Object> empty = new HashMap<>();
            empty.put("records", java.util.Collections.emptyList());
            empty.put("total", 0L);
            empty.put("content", java.util.Collections.emptyList());
            return R.ok(empty);
        }
        LambdaQueryWrapper<Post> q = new LambdaQueryWrapper<Post>()
                .in(Post::getId, ids)
                .orderByDesc(Post::getId);
        if (keyword != null && !keyword.isBlank()) {
            q.and(w -> w.like(Post::getTitle, keyword).or().like(Post::getContent, keyword));
        }
        Page<Post> p = postMapper.selectPage(new Page<>(page, size), q);
        Map<String, Object> res = new HashMap<>();
        Map<Long, String> authorNames = batchAuthorNames(
                p.getRecords().stream().map(Post::getUserId).filter(Objects::nonNull).collect(Collectors.toSet()));
        res.put("records", p.getRecords().stream().map(x -> postVo(x, uid, authorNames)).collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    private void replacePostAttachments(Long postId, List<PostAttachment> items) {
        postFileMapper.delete(new LambdaQueryWrapper<PostFile>().eq(PostFile::getPostId, postId));
        for (PostAttachment a : items) {
            if (a.getHash() == null || a.getHash().isBlank()) {
                continue;
            }
            FileStorageDedup ded = fileStorageDedupMapper.selectById(a.getHash());
            if (ded == null) {
                throw new BusinessException("附件未上传或 hash 无效");
            }
            String ft = a.getFileType();
            if (ft == null || ft.isBlank()) {
                String ct = ded.getContentType();
                if (ct != null && ct.toLowerCase().startsWith("video/")) {
                    ft = "VIDEO";
                } else {
                    ft = "FILE";
                }
            }
            if (!List.of("FILE", "VIDEO").contains(ft)) {
                throw new BusinessException("fileType 须为 FILE 或 VIDEO");
            }
            PostFile pf = new PostFile();
            pf.setPostId(postId);
            pf.setFileType(ft);
            pf.setFileHash(a.getHash());
            pf.setObjectKey(ded.getObjectKey());
            pf.setOriginalName(a.getOriginalName());
            pf.setFileSize(a.getSize() != null ? a.getSize() : 0L);
            pf.setCreatedAt(LocalDateTime.now());
            postFileMapper.insert(pf);
        }
    }

    private List<Map<String, Object>> postAttachmentVos(Long postId) {
        List<PostFile> files = postFileMapper.selectList(
                new LambdaQueryWrapper<PostFile>().eq(PostFile::getPostId, postId).orderByAsc(PostFile::getId));
        return files.stream().map(this::postFileToVo).collect(Collectors.toList());
    }

    private Map<String, Object> postFileToVo(PostFile f) {
        Map<String, Object> x = new HashMap<>();
        x.put("id", f.getId());
        x.put("fileType", f.getFileType());
        x.put("fileHash", f.getFileHash());
        x.put("objectKey", f.getObjectKey());
        x.put("originalName", f.getOriginalName());
        x.put("fileSize", f.getFileSize());
        x.put("url", fileStorageService.publicUrl(f.getObjectKey()));
        FileStorageDedup ded = fileStorageDedupMapper.selectById(f.getFileHash());
        x.put("contentType", ded != null ? ded.getContentType() : null);
        return x;
    }

    private void assertAdminOrAuthor(Post p) {
        Long uid = CurrentUser.id();
        User me = userMapper.selectById(uid);
        boolean admin = me != null && Roles.ADMIN.equals(me.getRole());
        if (!admin && (p.getUserId() == null || !p.getUserId().equals(uid))) {
            throw new BusinessException("无权操作该帖");
        }
    }

    private Map<Long, String> batchAuthorNames(Set<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<User> users = userMapper.selectList(new LambdaQueryWrapper<User>().in(User::getId, userIds));
        return users.stream().collect(Collectors.toMap(User::getId, User::effectiveDisplayName, (a, b) -> a));
    }

    private Map<String, Object> postVo(Post p) {
        return postVo(p, null, null);
    }

    private Map<String, Object> postVo(Post p, Long currentUserId, Map<Long, String> authorNames) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", p.getId());
        m.put("title", p.getTitle());
        m.put("content", p.getContent());
        m.put("userId", p.getUserId());
        if (p.getUserId() != null) {
            if (authorNames != null && authorNames.containsKey(p.getUserId())) {
                m.put("authorName", authorNames.get(p.getUserId()));
            } else {
                User u = userMapper.selectById(p.getUserId());
                m.put("authorName", u != null ? u.effectiveDisplayName() : null);
            }
        } else {
            m.put("authorName", null);
        }
        m.put("likes", postLikeMapper.countByPost(p.getId()));
        m.put("favorites", postFavoriteMapper.countByPost(p.getId()));
        long cc = commentMapper.selectCount(new LambdaQueryWrapper<Comment>().eq(Comment::getPostId, p.getId()));
        m.put("commentCount", cc);
        m.put("createdAt", p.getCreatedAt());
        m.put("postAttachments", postAttachmentVos(p.getId()));
        if (currentUserId != null) {
            m.put("liked", postLikeMapper.countByPostAndUser(p.getId(), currentUserId) > 0);
            m.put("favorited", postFavoriteMapper.countByPostAndUser(p.getId(), currentUserId) > 0);
        }
        return m;
    }

    private Map<Long, User> batchUsers(Set<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return Map.of();
        }
        List<User> users = userMapper.selectList(new LambdaQueryWrapper<User>().in(User::getId, userIds));
        return users.stream().collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));
    }

    private void deleteCommentSubtree(Long postId, Long commentId) {
        List<Comment> children = commentMapper.selectList(
                new LambdaQueryWrapper<Comment>()
                        .eq(Comment::getPostId, postId)
                        .eq(Comment::getParentId, commentId));
        for (Comment ch : children) {
            deleteCommentSubtree(postId, ch.getId());
        }
        commentMapper.deleteById(commentId);
    }

    private String resolveAvatarPublicUrl(User u) {
        if (u == null || u.getAvatar() == null || u.getAvatar().isBlank()) {
            return null;
        }
        String a = u.getAvatar().trim();
        // 已是浏览器可用的相对路径（如本系统 /api/files/public?k=）
        if (a.startsWith("/")) {
            return a;
        }
        if (a.startsWith("http://") || a.startsWith("https://")) {
            return a;
        }
        return fileStorageService.publicUrl(a);
    }

    private Map<String, Object> commentVo(Comment c, Map<Long, User> userMap) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", c.getId());
        m.put("postId", c.getPostId());
        m.put("parentId", c.getParentId());
        m.put("userId", c.getUserId());
        m.put("content", c.getContent());
        m.put("createdAt", c.getCreatedAt());
        User u = c.getUserId() != null ? userMap.get(c.getUserId()) : null;
        m.put("authorName", u != null ? u.effectiveDisplayName() : null);
        m.put("levelLabel", u != null ? levelTierService.labelForUserScore(u.getLevelScore()) : null);
        m.put("authorAvatar", u != null ? resolveAvatarPublicUrl(u) : null);
        return m;
    }

    private Map<String, Object> commentVo(Comment c) {
        if (c == null) {
            return Map.of();
        }
        if (c.getUserId() == null) {
            return commentVo(c, Map.of());
        }
        return commentVo(c, batchUsers(Set.of(c.getUserId())));
    }

    @Data
    public static class PostBody {
        private String title;
        private String content;
        private List<PostAttachment> attachments;
    }

    @Data
    public static class PostAttachment {
        private String hash;
        private String fileType;
        private String originalName;
        private Long size;
    }

    @Data
    public static class CommentBody {
        private String content;
        private Long parentId;
    }
}
