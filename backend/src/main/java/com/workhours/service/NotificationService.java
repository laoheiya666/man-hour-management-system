package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.constant.Roles;
import com.workhours.entity.Notification;
import com.workhours.entity.User;
import com.workhours.entity.WorkHourAdjustment;
import com.workhours.mapper.NotificationMapper;
import com.workhours.mapper.UserMapper;
import com.workhours.ws.WsSessionManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class NotificationService {

    public static final Set<String> TASK_REF_NOTIFICATION_TYPES = Set.of(
            "TASK_ASSIGNED",
            "TASK_UPDATED",
            "TASK_WITHDRAWN",
            "TASK_REMIND",
            "TASK_FILE",
            "TASK_DONE",
            "TASK_BACK",
            "TASK",
            "TASK_DELAY",
            "TASK_EXPIRED",
            "TASK_DEADLINE_SOON",
            "TASK_TERMINATE_REQUEST"
    );

    public static final Set<String> FORUM_NOTIFICATION_TYPES = Set.of(
            "FORUM_COMMENT", "FORUM_REPLY", "FORUM_LIKE");

    public static final String ANNOUNCEMENT = "ANNOUNCEMENT";

    public static final Set<String> EMPLOYEE_TASK_TAB_TYPES = employeeTaskTabTypes();

    /** 管理后台通知页「任务」Tab：审核、工时调整结果等 */
    public static final Set<String> ADMIN_CONSOLE_TASK_TAB_TYPES = Set.of(
            "TASK_REJECT",
            "TASK_REVIEW",
            "TASK_DELAY_REQUEST",
            "WH_ADJUST_DONE",
            "WH_ADJUST_REQUEST",
            "TASK",
            "TASK_ASSIGNED",
            "TASK_UPDATED",
            "TASK_WITHDRAWN",
            "TASK_REMIND",
            "TASK_FILE",
            "TASK_DONE",
            "TASK_BACK",
            "TASK_EXPIRED",
            "TASK_DEADLINE_SOON",
            "TASK_TERMINATE_RESOLVED"
    );

    private static Set<String> employeeTaskTabTypes() {
        Set<String> s = new HashSet<>(TASK_REF_NOTIFICATION_TYPES);
        s.add("WH_ADJUST");
        s.add("WH_ADJUST_DENIED");
        return Set.copyOf(s);
    }

    private final NotificationMapper notificationMapper;
    private final UserMapper userMapper;
    private final WsSessionManager wsSessionManager;
    private final StringRedisTemplate redisTemplate;

    public NotificationService(
            NotificationMapper notificationMapper,
            UserMapper userMapper,
            WsSessionManager wsSessionManager,
            @Autowired(required = false) StringRedisTemplate redisTemplate
    ) {
        this.notificationMapper = notificationMapper;
        this.userMapper = userMapper;
        this.wsSessionManager = wsSessionManager;
        this.redisTemplate = redisTemplate;
    }

    /** 向所有管理员各发一条通知（截止提醒、自动过期等） */
    @Transactional
    public void notifyAllAdmins(String title, String content, String type, Long refId) {
        List<User> admins = userMapper.selectList(
                new LambdaQueryWrapper<User>().eq(User::getRole, Roles.ADMIN));
        for (User a : admins) {
            notifyUser(a.getId(), title, content, type, refId);
        }
    }

    /** 向所有员工（USER）各发一条通知（公告新建/更新等） */
    @Transactional
    public void notifyAllEmployees(String title, String content, String type, Long refId) {
        List<User> employees = userMapper.selectList(
                new LambdaQueryWrapper<User>().eq(User::getRole, Roles.USER));
        for (User u : employees) {
            notifyUser(u.getId(), title, content, type, refId);
        }
    }

    private Set<String> taskTypesForConsole(boolean adminConsole) {
        return adminConsole ? ADMIN_CONSOLE_TASK_TAB_TYPES : EMPLOYEE_TASK_TAB_TYPES;
    }

    @Transactional
    public void notifyUser(Long userId, String title, String content, String type, Long refId) {
        Notification n = new Notification();
        n.setUserId(userId);
        n.setTitle(title);
        n.setContent(content);
        n.setReadFlag(false);
        n.setType(type);
        n.setRefId(refId);
        notificationMapper.insert(n);
        String payload = "{\"type\":\"notification\"}";
        if (redisTemplate != null) {
            redisTemplate.convertAndSend("wh:notify", String.valueOf(userId));
        } else {
            wsSessionManager.sendToUser(userId, payload);
        }
        if (type != null
                && (ADMIN_CONSOLE_TASK_TAB_TYPES.contains(type)
                        || TASK_REF_NOTIFICATION_TYPES.contains(type)
                        || "WH_ADJUST".equals(type)
                        || "WH_ADJUST_DENIED".equals(type)
                        || "TASK_TERMINATE_RESOLVED".equals(type))) {
            publishMyTasksStale(userId);
        }
    }

    /** 仅推送通知铃铛刷新（不插入记录），用于撤回协商后让对端未读数立即更新。 */
    public void publishNotificationBellRefresh(Long userId) {
        if (userId == null) {
            return;
        }
        String payload = "{\"type\":\"notification\"}";
        if (redisTemplate != null) {
            redisTemplate.convertAndSend("wh:notify", String.valueOf(userId));
        } else {
            wsSessionManager.sendToUser(userId, payload);
        }
    }

    /**
     * 工时协商发起方撤回：删除此前发给对端的「待处理」通知（员工 WH_ADJUST / 各管理员 WH_ADJUST_REQUEST），并推送铃铛刷新。
     */
    @Transactional
    public void revokeWorkHourNegotiationPendingNotifications(WorkHourAdjustment a) {
        if (a == null || a.getId() == null) {
            return;
        }
        Long refId = a.getId();
        if ("ADMIN".equals(a.getInitiator())) {
            deleteByRefIdAndType(refId, "WH_ADJUST");
            publishNotificationBellRefresh(a.getUserId());
        } else if ("EMPLOYEE".equals(a.getInitiator())) {
            deleteByRefIdAndType(refId, "WH_ADJUST_REQUEST");
            List<User> admins =
                    userMapper.selectList(new LambdaQueryWrapper<User>().eq(User::getRole, Roles.ADMIN));
            for (User u : admins) {
                publishNotificationBellRefresh(u.getId());
                publishMyTasksStale(u.getId());
            }
        }
        publishMyTasksStale(a.getUserId());
    }

    /**
     * 推送 WebSocket：接收方若在「我的任务」页应重新拉取列表（与通知铃铛并列的独立消息，避免刷屏式的全量通知刷新假设）。
     */
    public void publishMyTasksStale(Long userId) {
        if (userId == null) {
            return;
        }
        String payload = "{\"type\":\"my_tasks\"}";
        if (redisTemplate != null) {
            redisTemplate.convertAndSend("wh:my_tasks", String.valueOf(userId));
        } else {
            wsSessionManager.sendToUser(userId, payload);
        }
    }

    /**
     * 必读公告新建/更新后推送 WebSocket，前端无需刷新即可重新校验 {@code /mandatory-check}。
     */
    public void publishMandatoryRecheck(Long userId) {
        String payload = "{\"type\":\"mandatory_announcement\"}";
        if (redisTemplate != null) {
            redisTemplate.convertAndSend("wh:mandatory", String.valueOf(userId));
        } else {
            wsSessionManager.sendToUser(userId, payload);
        }
    }

    /** 仅员工：管理端不强制弹出必读公告页 */
    public void publishMandatoryRecheckForAllLoginUsers() {
        List<User> users = userMapper.selectList(new LambdaQueryWrapper<User>().eq(User::getRole, Roles.USER));
        for (User u : users) {
            publishMandatoryRecheck(u.getId());
        }
    }

    public Page<Notification> page(Long userId, int page, int size, Boolean read, String keyword,
                                 String tab, boolean adminConsole) {
        LambdaQueryWrapper<Notification> q = new LambdaQueryWrapper<Notification>()
                .eq(Notification::getUserId, userId);
        if (read != null) {
            q.eq(Notification::getReadFlag, read);
        }
        if (keyword != null && !keyword.isBlank()) {
            q.and(w -> w.like(Notification::getTitle, keyword).or().like(Notification::getContent, keyword));
        }
        Set<String> taskTypes = taskTypesForConsole(adminConsole);
        if ("task".equalsIgnoreCase(tab)) {
            q.in(Notification::getType, taskTypes);
        } else if ("forum".equalsIgnoreCase(tab)) {
            q.in(Notification::getType, FORUM_NOTIFICATION_TYPES);
        } else if ("other".equalsIgnoreCase(tab)) {
            q.and(w -> w.isNull(Notification::getType)
                    .or(x -> x.notIn(Notification::getType, FORUM_NOTIFICATION_TYPES)
                            .notIn(Notification::getType, taskTypes)));
        }
        /* 未读优先，同已读状态下按时间倒序 */
        q.orderByAsc(Notification::getReadFlag).orderByDesc(Notification::getCreatedAt);
        return notificationMapper.selectPage(new Page<>(page, size), q);
    }

    public Map<String, Long> unreadCountsByTab(Long userId, boolean adminConsole) {
        List<Notification> list = notificationMapper.selectList(
                new LambdaQueryWrapper<Notification>()
                        .eq(Notification::getUserId, userId)
                        .eq(Notification::getReadFlag, false));
        Set<String> taskTypes = taskTypesForConsole(adminConsole);
        long task = 0;
        long forum = 0;
        long other = 0;
        for (Notification n : list) {
            String t = n.getType();
            if (FORUM_NOTIFICATION_TYPES.contains(t)) {
                forum++;
            } else if (t != null && taskTypes.contains(t)) {
                task++;
            } else {
                other++;
            }
        }
        return Map.of("task", task, "forum", forum, "other", other);
    }

    @Transactional
    public void markRead(Long userId, Long id) {
        Notification n = notificationMapper.selectById(id);
        if (n == null || !n.getUserId().equals(userId)) {
            return;
        }
        n.setReadFlag(true);
        notificationMapper.updateById(n);
    }

    /** 当前用户删除自己的一条通知 */
    @Transactional
    public boolean deleteForUser(Long userId, Long notificationId) {
        if (notificationId == null) {
            return false;
        }
        int n = notificationMapper.delete(
                new LambdaQueryWrapper<Notification>()
                        .eq(Notification::getId, notificationId)
                        .eq(Notification::getUserId, userId));
        return n > 0;
    }

    @Transactional
    public int markReadAllForTaskRef(Long userId, Long taskId) {
        if (taskId == null) {
            return 0;
        }
        return notificationMapper.update(
                null,
                new LambdaUpdateWrapper<Notification>()
                        .set(Notification::getReadFlag, true)
                        .eq(Notification::getUserId, userId)
                        .eq(Notification::getRefId, taskId)
                        .eq(Notification::getReadFlag, false)
                        .in(Notification::getType, TASK_REF_NOTIFICATION_TYPES));
    }

    /**
     * 公告已「确认已读」（含必读页）时：将对应 ANNOUNCEMENT 通知一并标已读，避免铃铛仍显示未读。
     */
    @Transactional
    public int markReadAllForAnnouncementRef(Long userId, Long announcementId) {
        if (userId == null || announcementId == null) {
            return 0;
        }
        return notificationMapper.update(
                null,
                new LambdaUpdateWrapper<Notification>()
                        .set(Notification::getReadFlag, true)
                        .eq(Notification::getUserId, userId)
                        .eq(Notification::getRefId, announcementId)
                        .eq(Notification::getReadFlag, false)
                        .eq(Notification::getType, ANNOUNCEMENT));
    }

    /** 当前用户全部未读通知标为已读 */
    @Transactional
    public int markAllRead(Long userId) {
        return notificationMapper.update(
                null,
                new LambdaUpdateWrapper<Notification>()
                        .set(Notification::getReadFlag, true)
                        .eq(Notification::getUserId, userId)
                        .eq(Notification::getReadFlag, false));
    }

    /** 按业务引用删除通知（如员工撤回审核，撤销全部管理员的 TASK_REVIEW） */
    @Transactional
    public void deleteByRefIdAndType(Long refId, String type) {
        if (refId == null || type == null || type.isBlank()) {
            return;
        }
        notificationMapper.delete(
                new LambdaQueryWrapper<Notification>()
                        .eq(Notification::getRefId, refId)
                        .eq(Notification::getType, type));
    }
}
