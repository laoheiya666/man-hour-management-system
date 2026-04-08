package com.workhours.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workhours.common.R;
import com.workhours.entity.Post;
import com.workhours.entity.User;
import com.workhours.mapper.PostLikeMapper;
import com.workhours.mapper.PostMapper;
import com.workhours.mapper.PostViewMapper;
import com.workhours.service.UserService;
import com.workhours.util.CurrentUser;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final PostMapper postMapper;
    private final PostLikeMapper postLikeMapper;
    private final PostViewMapper postViewMapper;

    @GetMapping("/me")
    public R<Map<String, Object>> me() {
        User u = userService.getById(CurrentUser.id());
        return R.ok(userService.toVo(u));
    }

    @GetMapping("/me/stats")
    public R<Map<String, Object>> myStats() {
        Long uid = CurrentUser.id();
        long published = postMapper.selectCount(new LambdaQueryWrapper<Post>().eq(Post::getUserId, uid));
        long viewed = postViewMapper.countDistinctPostsByUser(uid);
        long likesRecv = postLikeMapper.countLikesReceivedByUser(uid);
        Map<String, Object> m = new HashMap<>();
        m.put("postsPublished", published);
        m.put("postsViewed", viewed);
        m.put("likesReceived", likesRecv);
        return R.ok(m);
    }

    @PutMapping("/me/avatar")
    public R<Map<String, Object>> updateMyAvatar(@RequestBody AvatarBody body) {
        userService.updateAvatar(CurrentUser.id(), body.getAvatarUrl());
        return R.ok(userService.toVo(userService.getById(CurrentUser.id())));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String role
    ) {
        Page<User> p = userService.page(page, size, keyword, role);
        Map<String, Object> res = new HashMap<>();
        res.put("records", p.getRecords().stream().map(userService::toVo).collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> create(@RequestBody UserBody body) {
        User u = userService.create(body.getUsername(), body.getPassword(), body.getRole(), body.getLevelScore());
        return R.ok(userService.toVo(u));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> update(@PathVariable Long id, @RequestBody UserBody body) {
        userService.update(id, body.getUsername(), body.getPassword(), body.getRole(), body.getLevelScore());
        return R.ok(userService.toVo(userService.getById(id)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> delete(@PathVariable Long id) {
        userService.delete(id);
        return R.ok();
    }

    @Data
    public static class UserBody {
        private String username;
        private String password;
        private String role;
        private Integer levelScore;
    }

    @Data
    public static class AvatarBody {
        private String avatarUrl;
    }
}
