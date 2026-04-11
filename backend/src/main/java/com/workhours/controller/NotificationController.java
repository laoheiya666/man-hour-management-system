package com.workhours.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.R;
import com.workhours.constant.Roles;
import com.workhours.entity.Notification;
import com.workhours.entity.User;
import com.workhours.mapper.UserMapper;
import com.workhours.service.NotificationService;
import com.workhours.util.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;
    private final UserMapper userMapper;

    private boolean isAdminConsole() {
        User u = userMapper.selectById(CurrentUser.id());
        return u != null && Roles.ADMIN.equals(u.getRole());
    }

    @GetMapping("/unread-count")
    public R<Map<String, Long>> unreadCount() {
        /* 与 unread-by-tab 分类合计一致，避免与通知列表 Tab 角标不同步 */
        Map<String, Long> m = notificationService.unreadCountsByTab(CurrentUser.id(), isAdminConsole());
        long c = m.getOrDefault("task", 0L) + m.getOrDefault("forum", 0L) + m.getOrDefault("other", 0L);
        return R.ok(Map.of("count", c));
    }

    @GetMapping("/unread-by-tab")
    public R<Map<String, Long>> unreadByTab() {
        return R.ok(notificationService.unreadCountsByTab(CurrentUser.id(), isAdminConsole()));
    }

    @GetMapping
    public R<Map<String, Object>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) Boolean read,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String tab
    ) {
        Page<Notification> p = notificationService.page(CurrentUser.id(), page, size, read, keyword, tab, isAdminConsole());
        Map<String, Object> res = new HashMap<>();
        res.put("records", p.getRecords().stream().map(this::toVo).collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @PostMapping("/mark-all-read")
    public R<Integer> markAllRead() {
        int n = notificationService.markAllRead(CurrentUser.id());
        return R.ok(n);
    }

    @PostMapping("/{id}/read")
    public R<Void> markRead(@PathVariable Long id) {
        notificationService.markRead(CurrentUser.id(), id);
        return R.ok();
    }

    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable Long id) {
        if (!notificationService.deleteForUser(CurrentUser.id(), id)) {
            return R.fail("通知不存在或无权删除");
        }
        return R.ok();
    }

    /**
     * 员工打开任务详情后调用：将该任务相关的未读通知一并标记为已读（清除铃铛角标逻辑与用户“已查看任务”对齐）。
     */
    @PostMapping("/mark-read-for-task/{taskId}")
    public R<Integer> markReadForTask(@PathVariable Long taskId) {
        int n = notificationService.markReadAllForTaskRef(CurrentUser.id(), taskId);
        return R.ok(n);
    }

    private Map<String, Object> toVo(Notification n) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", n.getId());
        m.put("title", n.getTitle());
        m.put("content", n.getContent());
        m.put("read", n.getReadFlag());
        m.put("createdAt", n.getCreatedAt());
        m.put("type", n.getType());
        m.put("refId", n.getRefId());
        return m;
    }
}
