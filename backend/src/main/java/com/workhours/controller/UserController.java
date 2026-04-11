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
import java.util.List;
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
        return R.ok(userService.toMeVo(u));
    }

    @PutMapping("/me/work-hour-simple-export-columns")
    public R<Map<String, Object>> updateMyWorkHourExportColumns(@RequestBody WorkHourExportColumnsBody body) {
        List<String> cols = body.getColumns() == null ? List.of() : body.getColumns();
        userService.updateWorkHourExportColumns(CurrentUser.id(), cols);
        return R.ok(userService.toMeVo(userService.getById(CurrentUser.id())));
    }

    /** 员工个人：工时导出（简版/完整版）是否在表格上方附带汇总统计 */
    @PutMapping("/me/work-hour-export-summary")
    public R<Map<String, Object>> updateMyWorkHourExportSummary(@RequestBody WorkHourExportSummaryBody body) {
        boolean on = body == null || body.getEnabled() == null || Boolean.TRUE.equals(body.getEnabled());
        userService.updateWorkHourExportSummary(CurrentUser.id(), on);
        return R.ok(userService.toMeVo(userService.getById(CurrentUser.id())));
    }

    /** 当前用户：任务列表「仅看在办」开关（写入数据库，跨浏览器同步） */
    @PutMapping("/me/task-list-active-only")
    public R<Map<String, Object>> updateMyTaskListActiveOnly(@RequestBody TaskListActiveOnlyBody body) {
        boolean on = body != null && Boolean.TRUE.equals(body.getEnabled());
        userService.updateTaskListActiveOnly(CurrentUser.id(), on);
        return R.ok(userService.toMeVo(userService.getById(CurrentUser.id())));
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
        return R.ok(userService.toMeVo(userService.getById(CurrentUser.id())));
    }

    @PutMapping("/me/password")
    public R<Map<String, Object>> updateMyPassword(@RequestBody UpdatePasswordBody body) {
        userService.updateOwnPassword(CurrentUser.id(), body.getCurrentPassword(), body.getNewPassword());
        return R.ok(userService.toMeVo(userService.getById(CurrentUser.id())));
    }

    /** 当前用户修改自己的显示名（空串表示清除自定义名，界面回落为登录名） */
    @PutMapping("/me/display-name")
    public R<Map<String, Object>> updateMyDisplayName(@RequestBody DisplayNameBody body) {
        String raw = body != null ? body.getDisplayName() : null;
        userService.updateMyDisplayName(CurrentUser.id(), raw);
        return R.ok(userService.toMeVo(userService.getById(CurrentUser.id())));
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
        User u = userService.create(
                body.getUsername(), body.getPassword(), body.getRole(), body.getLevelScore(), body.getDisplayName());
        return R.ok(userService.toVo(u));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> update(@PathVariable Long id, @RequestBody UserBody body) {
        userService.update(
                id, body.getUsername(), body.getPassword(), body.getRole(), body.getLevelScore(), body.getDisplayName());
        return R.ok(userService.toVo(userService.getById(id)));
    }

    /** 管理员：修改指定用户头像（URL 与员工自行上传接口规则一致） */
    @PutMapping("/{id}/avatar")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> updateUserAvatar(@PathVariable Long id, @RequestBody AvatarBody body) {
        userService.updateAvatar(id, body != null ? body.getAvatarUrl() : null);
        return R.ok(userService.toVo(userService.getById(id)));
    }

    /** 管理员：封禁用户（时长由 preset / customHours 决定） */
    @PutMapping("/{id}/ban")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> banUser(@PathVariable Long id, @RequestBody BanBody body) {
        String preset = body != null ? body.getBanPreset() : null;
        Integer ch = body != null ? body.getCustomHours() : null;
        userService.banUser(id, preset, ch, CurrentUser.id());
        return R.ok(userService.toVo(userService.getById(id)));
    }

    /** 管理员：解除封禁 */
    @PutMapping("/{id}/unban")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> unbanUser(@PathVariable Long id) {
        userService.unbanUser(id);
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
        /** 自定义显示名（存库）；空串清除；null 表示不修改（仅更新接口） */
        private String displayName;
    }

    @Data
    public static class DisplayNameBody {
        /** 自定义显示名；null 或空串表示清除 */
        private String displayName;
    }

    @Data
    public static class BanBody {
        /** 1h | 1d | 1w | 1m | permanent | custom */
        private String banPreset;
        /** banPreset=custom 时有效，单位：小时 */
        private Integer customHours;
    }

    @Data
    public static class AvatarBody {
        private String avatarUrl;
    }

    @Data
    public static class UpdatePasswordBody {
        private String currentPassword;
        private String newPassword;
    }

    @Data
    public static class WorkHourExportColumnsBody {
        /** 空数组表示清除个人配置，使用全站默认 */
        private List<String> columns;
    }

    @Data
    public static class WorkHourExportSummaryBody {
        /** false 表示导出不要顶部汇总块 */
        private Boolean enabled;
    }

    @Data
    public static class TaskListActiveOnlyBody {
        private Boolean enabled;
    }
}
