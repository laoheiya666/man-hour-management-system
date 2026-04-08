package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.BusinessException;
import com.workhours.constant.Roles;
import com.workhours.constant.TaskTimelineEventType;
import com.workhours.constant.TaskStatus;
import com.workhours.entity.*;
import com.workhours.mapper.*;
import com.workhours.util.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TaskService {

    private final TaskMapper taskMapper;
    private final ProjectMapper projectMapper;
    private final UserMapper userMapper;
    private final TaskFileMapper taskFileMapper;
    private final FileStorageDedupMapper fileStorageDedupMapper;
    private final WorkLogMapper workLogMapper;
    private final WorkHourAdjustmentMapper workHourAdjustmentMapper;
    private final NotificationService notificationService;
    private final SystemSettingService systemSettingService;
    private final ProjectFileMapper projectFileMapper;
    private final FileStorageService fileStorageService;
    private final TaskTimelineEventMapper taskTimelineEventMapper;

    public Map<String, Object> toVo(Task t) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", t.getId());
        m.put("title", t.getTitle());
        m.put("projectId", t.getProjectId());
        m.put("assigneeId", t.getUserId());
        Project p = projectMapper.selectById(t.getProjectId());
        User u = userMapper.selectById(t.getUserId());
        m.put("projectName", p != null ? p.getTitle() : null);
        m.put("assigneeName", u != null ? u.getUsername() : null);
        if (t.getStdWorkHourSnapshot() != null) {
            m.put("stdWorkHour", t.getStdWorkHourSnapshot());
        } else {
            m.put("stdWorkHour", p != null ? p.getStdWorkHour() : null);
        }
        m.put("status", t.getStatus());
        m.put("description", "");
        m.put("createdAt", t.getCreatedAt());
        m.put("startTime", t.getStartTime());
        m.put("endTime", t.getEndTime());
        m.put("updatedAt", t.getUpdatedAt());
        m.put("submitDeadline", t.getSubmitDeadline());
        m.put("reworkDeadline", t.getReworkDeadline());
        m.put("delayCount", t.getDelayCount());
        m.put("rejectApplyCount", t.getRejectApplyCount());
        m.put("reworkRound", t.getReworkRound());
        m.put("assignedAt", t.getAssignedAt());
        m.put("rejectReason", t.getRejectReason());
        m.put("pendingDelayMinutes", t.getPendingDelayMinutes());
        m.put("deliveryContent", t.getDeliveryContent());
        m.put("pendingLogHours", t.getPendingLogHours());
        return m;
    }

    /** 该负责人名下，按任务 id 升序累计到当前任务的序号（第几个分配给他的任务）。 */
    public int employeeTaskSeq(Task t) {
        if (t.getUserId() == null) {
            return 0;
        }
        Long c = taskMapper.selectCount(new LambdaQueryWrapper<Task>()
                .eq(Task::getUserId, t.getUserId())
                .le(Task::getId, t.getId()));
        return c == null ? 0 : c.intValue();
    }

    /**
     * 员工端列表/详情：不暴露项目数据库 id 等，仅展示业务序号与项目名称、标准工时等。
     */
    public Map<String, Object> toEmployeeVo(Task t) {
        Map<String, Object> m = toVo(t);
        m.remove("projectId");
        m.remove("assigneeId");
        m.remove("assigneeName");
        m.put("employeeTaskSeq", employeeTaskSeq(t));
        return m;
    }

    public Map<String, Object> toEmployeeDetailVo(Task t) {
        Map<String, Object> m = toDetailVo(t);
        m.remove("projectId");
        m.remove("assigneeId");
        m.remove("assigneeName");
        m.put("employeeTaskSeq", employeeTaskSeq(t));
        return m;
    }

    /**
     * 任务详情（含项目富文本、项目附件、任务附件），供员工与管理员查看单任务时使用。
     */
    public Map<String, Object> toDetailVo(Task t) {
        Map<String, Object> m = new HashMap<>(toVo(t));
        Project p = projectMapper.selectById(t.getProjectId());
        if (p != null) {
            m.put("projectContent", p.getContent() != null ? p.getContent() : "");
            m.put("projectNoFilesConfirmed", p.getNoFilesConfirmed() != null && p.getNoFilesConfirmed());
            List<ProjectFile> pfiles = projectFileMapper.selectList(
                    new LambdaQueryWrapper<ProjectFile>().eq(ProjectFile::getProjectId, p.getId()).orderByAsc(ProjectFile::getId));
            m.put("projectAttachments", pfiles.stream().map(this::projectFileToVo).collect(Collectors.toList()));
        } else {
            m.put("projectContent", "");
            m.put("projectNoFilesConfirmed", false);
            m.put("projectAttachments", List.of());
        }
        List<Map<String, Object>> drafts = taskFileMapper.selectList(
                        new LambdaQueryWrapper<TaskFile>()
                                .eq(TaskFile::getTaskId, t.getId())
                                .isNull(TaskFile::getTimelineEventId)
                                .orderByAsc(TaskFile::getId))
                .stream()
                .map(this::taskFileToVo)
                .collect(Collectors.toList());
        m.put("draftTaskAttachments", drafts);
        m.put("taskAttachments", List.of());
        m.put("timeline", timelineToVoList(t.getId()));
        return m;
    }

    private Long appendTimeline(Long taskId, String eventType, String contentHtml, Integer reworkRound) {
        TaskTimelineEvent e = new TaskTimelineEvent();
        e.setTaskId(taskId);
        e.setEventType(eventType);
        e.setContentHtml(contentHtml);
        e.setReworkRound(reworkRound);
        e.setCreatedAt(LocalDateTime.now());
        taskTimelineEventMapper.insert(e);
        return e.getId();
    }

    private void bindDraftFilesToTimelineEvent(Long taskId, Long timelineEventId) {
        taskFileMapper.update(
                null,
                new LambdaUpdateWrapper<TaskFile>()
                        .set(TaskFile::getTimelineEventId, timelineEventId)
                        .eq(TaskFile::getTaskId, taskId)
                        .isNull(TaskFile::getTimelineEventId));
    }

    private List<Map<String, Object>> timelineToVoList(Long taskId) {
        List<TaskTimelineEvent> list = taskTimelineEventMapper.selectList(
                new LambdaQueryWrapper<TaskTimelineEvent>()
                        .eq(TaskTimelineEvent::getTaskId, taskId)
                        .orderByAsc(TaskTimelineEvent::getId));
        Map<Long, List<Map<String, Object>>> attsByEvent =
                taskFileMapper
                        .selectList(
                                new LambdaQueryWrapper<TaskFile>()
                                        .eq(TaskFile::getTaskId, taskId)
                                        .isNotNull(TaskFile::getTimelineEventId)
                                        .orderByAsc(TaskFile::getId))
                        .stream()
                        .collect(Collectors.groupingBy(TaskFile::getTimelineEventId, Collectors.mapping(this::taskFileToVo, Collectors.toList())));
        return list.stream()
                .map(e -> timelineEventToVo(e, attsByEvent.getOrDefault(e.getId(), List.of())))
                .collect(Collectors.toList());
    }

    private Map<String, Object> timelineEventToVo(TaskTimelineEvent e, List<Map<String, Object>> attachments) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", e.getId());
        m.put("eventType", e.getEventType());
        m.put("contentHtml", e.getContentHtml());
        m.put("reworkRound", e.getReworkRound());
        m.put("createdAt", e.getCreatedAt());
        m.put("attachments", attachments);
        return m;
    }

    private Map<String, Object> taskFileToVo(TaskFile f) {
        Map<String, Object> x = new HashMap<>();
        x.put("id", f.getId());
        x.put("fileType", f.getFileType());
        x.put("fileHash", f.getFileHash());
        x.put("originalName", f.getOriginalName());
        x.put("fileSize", f.getFileSize());
        x.put("url", fileStorageService.publicUrl(f.getObjectKey()));
        FileStorageDedup ded = fileStorageDedupMapper.selectById(f.getFileHash());
        x.put("contentType", ded != null ? ded.getContentType() : null);
        x.put("kind", "TASK");
        return x;
    }

    private Map<String, Object> projectFileToVo(ProjectFile f) {
        Map<String, Object> x = new HashMap<>();
        x.put("id", f.getId());
        x.put("fileHash", f.getFileHash());
        x.put("objectKey", f.getObjectKey());
        x.put("originalName", f.getOriginalName());
        x.put("url", fileStorageService.publicUrl(f.getObjectKey()));
        FileStorageDedup ded = fileStorageDedupMapper.selectById(f.getFileHash());
        x.put("contentType", ded != null ? ded.getContentType() : null);
        x.put("kind", "PROJECT");
        return x;
    }

    public Page<Task> page(int page, int size, Long projectId, Long assigneeId, String status, String keyword) {
        LambdaQueryWrapper<Task> q = new LambdaQueryWrapper<>();
        if (projectId != null) {
            q.eq(Task::getProjectId, projectId);
        }
        if (assigneeId != null) {
            q.eq(Task::getUserId, assigneeId);
        }
        if (status != null && !status.isBlank()) {
            q.eq(Task::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            q.like(Task::getTitle, keyword);
        }
        applyTaskStatusOrdering(q);
        return taskMapper.selectPage(new Page<>(page, size), q);
    }

    private void applyTaskStatusOrdering(LambdaQueryWrapper<Task> q) {
        List<String> order = systemSettingService.getTaskStatusOrderListForSort();
        if (order == null || order.isEmpty()) {
            q.last(
                    "ORDER BY CASE `status` "
                            + "WHEN 'PENDING_ACCEPT' THEN 1 "
                            + "WHEN 'REJECT_PENDING' THEN 2 "
                            + "WHEN 'IN_PROGRESS' THEN 3 "
                            + "WHEN 'PENDING_REVIEW' THEN 4 "
                            + "WHEN 'SENT_BACK' THEN 5 "
                            + "WHEN 'EXPIRED' THEN 90 "
                            + "WHEN 'COMPLETED' THEN 98 "
                            + "WHEN 'CANCELLED' THEN 99 "
                            + "ELSE 50 END ASC, id DESC");
            return;
        }
        String fieldArgs = order.stream()
                .map(s -> "'" + s.replace("\\", "\\\\").replace("'", "''") + "'")
                .collect(Collectors.joining(", "));
        String sql = "ORDER BY CASE WHEN FIELD(`status`, " + fieldArgs + ") = 0 THEN 999 ELSE FIELD(`status`, "
                + fieldArgs + ") END ASC, id DESC";
        q.last(sql);
    }

    @Transactional
    public Task create(Map<String, Object> body) {
        Task t = new Task();
        apply(t, body);
        Project p = projectMapper.selectById(t.getProjectId());
        if (p == null) {
            throw new BusinessException("项目不存在");
        }
        if (t.getTitle() == null || t.getTitle().isBlank()) {
            t.setTitle(p.getTitle());
        }
        User assigneeCheck = userMapper.selectById(t.getUserId());
        if (assigneeCheck == null) {
            throw new BusinessException("员工不存在");
        }
        if (assigneeCheck.getLevelScore() < p.getLevelLimit()) {
            throw new BusinessException("员工等级分不足，本项目要求最低 " + p.getLevelLimit() + " 分");
        }
        if (t.getSubmitDeadline() == null) {
            t.setSubmitDeadline(systemSettingService.resolveDefaultSubmitDeadlineForCreate());
        }
        assertSubmitDeadlineInFuture(t.getSubmitDeadline());
        t.setStatus(TaskStatus.PENDING_ACCEPT);
        t.setDelayCount(0);
        t.setRejectApplyCount(0);
        t.setReworkRound(0);
        t.setStdWorkHourSnapshot(p.getStdWorkHour());
        t.setAssignedAt(LocalDateTime.now());
        taskMapper.insert(t);
        appendTimeline(
                t.getId(),
                TaskTimelineEventType.TASK_ASSIGNED,
                "<p>管理员已下发任务，等待员工接受。</p>",
                0);
        notificationService.notifyUser(assigneeCheck.getId(), "新任务分配", "您有新的任务: " + t.getTitle(), "TASK_ASSIGNED", t.getId());
        return t;
    }

    private void apply(Task t, Map<String, Object> body) {
        if (body.containsKey("projectId")) {
            t.setProjectId(((Number) body.get("projectId")).longValue());
        }
        if (body.containsKey("userId")) {
            t.setUserId(((Number) body.get("userId")).longValue());
        }
        if (body.containsKey("assigneeId")) {
            t.setUserId(((Number) body.get("assigneeId")).longValue());
        }
        if (body.containsKey("title")) {
            t.setTitle(String.valueOf(body.get("title")));
        }
        if (body.containsKey("submitDeadline") && body.get("submitDeadline") != null) {
            t.setSubmitDeadline(LocalDateTime.parse(body.get("submitDeadline").toString().replace(" ", "T")));
        }
    }

    @Transactional
    public Task update(Long id, Map<String, Object> body) {
        assertAdmin();
        Task t = get(id);
        if (TaskStatus.COMPLETED.equals(t.getStatus())) {
            throw new BusinessException("已完成任务不可修改");
        }
        if (TaskStatus.CANCELLED.equals(t.getStatus())) {
            throw new BusinessException("已取消任务不可修改");
        }
        if (TaskStatus.EXPIRED.equals(t.getStatus())) {
            throw new BusinessException("已过期任务不可修改");
        }
        Long previousAssignee = t.getUserId();
        apply(t, body);
        if (body != null && body.containsKey("submitDeadline")) {
            assertSubmitDeadlineInFuture(t.getSubmitDeadline());
        }
        if (body.containsKey("projectId") || body.containsKey("assigneeId") || body.containsKey("userId")) {
            Project p = projectMapper.selectById(t.getProjectId());
            if (p == null) {
                throw new BusinessException("项目不存在");
            }
            User assignee = userMapper.selectById(t.getUserId());
            if (assignee == null) {
                throw new BusinessException("员工不存在");
            }
            if (assignee.getLevelScore() < p.getLevelLimit()) {
                throw new BusinessException("员工等级分不足，本项目要求最低 " + p.getLevelLimit() + " 分");
            }
        }
        boolean assigneeChanged =
                body != null
                        && (body.containsKey("assigneeId") || body.containsKey("userId"))
                        && !java.util.Objects.equals(previousAssignee, t.getUserId());
        if (assigneeChanged) {
            t.setAssignedAt(LocalDateTime.now());
            appendTimeline(
                    t.getId(),
                    TaskTimelineEventType.TASK_ASSIGNED,
                    "<p>管理员已将任务改派给您，请查收并处理。</p>",
                    0);
            User newAssignee = userMapper.selectById(t.getUserId());
            if (newAssignee != null) {
                notificationService.notifyUser(
                        newAssignee.getId(),
                        "新任务分配",
                        "您有新的任务: " + t.getTitle(),
                        "TASK_ASSIGNED",
                        t.getId());
            }
        }
        taskMapper.updateById(t);
        if (!assigneeChanged) {
            notificationService.notifyUser(
                    t.getUserId(),
                    "任务已更新",
                    "管理员已更新任务信息，请查看最新要求：" + t.getTitle(),
                    "TASK_UPDATED",
                    t.getId());
        }
        return t;
    }

    public Task get(Long id) {
        Task t = taskMapper.selectById(id);
        if (t == null) {
            throw new BusinessException("任务不存在");
        }
        return t;
    }

    /** 管理员或任务被指员工可查看 */
    public void assertCanView(Long taskId, Long userId) {
        Task t = get(taskId);
        User u = userMapper.selectById(userId);
        if (u != null && Roles.ADMIN.equals(u.getRole())) {
            return;
        }
        if (t.getUserId().equals(userId)) {
            return;
        }
        throw new BusinessException("无权查看该任务");
    }

    @Transactional
    public void delete(Long id) {
        assertAdmin();
        get(id);
        workHourAdjustmentMapper.delete(new LambdaQueryWrapper<WorkHourAdjustment>().eq(WorkHourAdjustment::getTaskId, id));
        workLogMapper.delete(new LambdaQueryWrapper<WorkLog>().eq(WorkLog::getTaskId, id));
        taskFileMapper.delete(new LambdaQueryWrapper<TaskFile>().eq(TaskFile::getTaskId, id));
        taskTimelineEventMapper.delete(new LambdaQueryWrapper<TaskTimelineEvent>().eq(TaskTimelineEvent::getTaskId, id));
        taskMapper.deleteById(id);
    }

    /** 管理员撤回：任务标记为已取消，并通知负责人 */
    @Transactional
    public Task withdrawByAdmin(Long id) {
        assertAdmin();
        Task t = get(id);
        if (TaskStatus.COMPLETED.equals(t.getStatus())) {
            throw new BusinessException("已完成任务不可撤回");
        }
        if (TaskStatus.CANCELLED.equals(t.getStatus())) {
            throw new BusinessException("任务已取消");
        }
        t.setStatus(TaskStatus.CANCELLED);
        taskMapper.updateById(t);
        notificationService.notifyUser(
                t.getUserId(),
                "任务已撤回",
                "管理员已撤回任务：" + t.getTitle(),
                "TASK_WITHDRAWN",
                t.getId());
        return t;
    }

    /** 管理员向负责人重发提醒（不改变状态） */
    @Transactional
    public Task remindAssignee(Long id) {
        assertAdmin();
        Task t = get(id);
        if (TaskStatus.COMPLETED.equals(t.getStatus())
                || TaskStatus.CANCELLED.equals(t.getStatus())
                || TaskStatus.EXPIRED.equals(t.getStatus())) {
            throw new BusinessException("当前状态不可提醒");
        }
        notificationService.notifyUser(
                t.getUserId(),
                "任务提醒",
                "请尽快查看并处理任务：" + t.getTitle(),
                "TASK_REMIND",
                t.getId());
        return t;
    }

    /** 任务级交付由员工提交；管理员不再上传此类附件。 */
    @Transactional
    public void attachAsAdmin(Long taskId, String hash, String fileType, String originalName, long size) {
        throw new BusinessException("管理员不可上传任务级交付附件，请由员工在任务详情中提交");
    }

    private void assertAssignee(Task t, Long uid) {
        if (!t.getUserId().equals(uid)) {
            throw new BusinessException("非本人任务");
        }
    }

    private void assertAdmin() {
        User u = userMapper.selectById(CurrentUser.id());
        if (u == null || !Roles.ADMIN.equals(u.getRole())) {
            throw new BusinessException("需要管理员权限");
        }
    }

    private void notifyAnyAdmin(String title, String content, String type, Long ref) {
        List<User> admins = userMapper.selectList(new LambdaQueryWrapper<User>().eq(User::getRole, Roles.ADMIN).last("LIMIT 5"));
        if (!admins.isEmpty()) {
            notificationService.notifyUser(admins.get(0).getId(), title, content, type, ref);
        }
    }

    private static void assertSubmitDeadlineInFuture(LocalDateTime deadline) {
        if (deadline != null && deadline.isBefore(LocalDateTime.now())) {
            throw new BusinessException("提交截止时间不能早于当前时间，请重新选择");
        }
    }

    @Transactional
    public Task accept(Long taskId, Long uid) {
        Task t = get(taskId);
        assertAssignee(t, uid);
        if (TaskStatus.EXPIRED.equals(t.getStatus())) {
            throw new BusinessException("任务已过期，无法接受");
        }
        if (!TaskStatus.PENDING_ACCEPT.equals(t.getStatus())) {
            throw new BusinessException("当前状态不可接受");
        }
        t.setStatus(TaskStatus.IN_PROGRESS);
        t.setStartTime(LocalDateTime.now());
        t.setRejectReason(null);
        taskMapper.updateById(t);
        int rrSnap = t.getReworkRound() == null ? 0 : t.getReworkRound();
        appendTimeline(
                taskId,
                TaskTimelineEventType.EMPLOYEE_ACCEPT,
                "<p>员工已接受任务，进入进行中。</p>",
                rrSnap);
        return t;
    }

    @Transactional
    public Task reject(Long taskId, Long uid, String reasonHtml) {
        Task t = get(taskId);
        assertAssignee(t, uid);
        if (TaskStatus.EXPIRED.equals(t.getStatus())) {
            throw new BusinessException("任务已过期，无法驳回");
        }
        if (!TaskStatus.PENDING_ACCEPT.equals(t.getStatus()) && !TaskStatus.SENT_BACK.equals(t.getStatus())) {
            throw new BusinessException("当前状态不可申请驳回");
        }
        if (reasonHtml == null || reasonHtml.isBlank()) {
            throw new BusinessException("请填写驳回原因");
        }
        int rrSnap = t.getReworkRound() == null ? 0 : t.getReworkRound();
        appendTimeline(taskId, TaskTimelineEventType.EMPLOYEE_REJECT_ASSIGN, reasonHtml, rrSnap);
        t.setStatus(TaskStatus.REJECT_PENDING);
        t.setRejectReason(reasonHtml);
        int rc = (t.getRejectApplyCount() == null ? 0 : t.getRejectApplyCount()) + 1;
        t.setRejectApplyCount(rc);
        taskMapper.updateById(t);
        notifyAnyAdmin("员工申请驳回任务", "任务 " + t.getId() + " 待您审批", "TASK_REJECT", t.getId());
        return t;
    }

    @Transactional
    public Task approveEmployeeReject(Long taskId, boolean approve) {
        assertAdmin();
        Task t = get(taskId);
        if (!TaskStatus.REJECT_PENDING.equals(t.getStatus())) {
            throw new BusinessException("状态不正确");
        }
        boolean fromRework = t.getReworkRound() != null && t.getReworkRound() > 0;
        if (approve) {
            t.setStatus(TaskStatus.CANCELLED);
        } else if (fromRework) {
            /* 打回后员工申请「不接受」被管理员拒绝：回到进行中，便于直接继续交付与再次提交 */
            t.setStatus(TaskStatus.IN_PROGRESS);
            t.setRejectReason(null);
            if (t.getStartTime() == null) {
                t.setStartTime(LocalDateTime.now());
            }
            int rrSnap = t.getReworkRound() == null ? 0 : t.getReworkRound();
            String pend =
                    t.getPendingLogHours() != null
                            ? "<p>管理员未同意您「不接受当前打回安排」的申请，任务继续进行中；请按打回说明完成交付后可再次提交审核。审核通过时将按已约定的 "
                                    + t.getPendingLogHours().stripTrailingZeros().toPlainString()
                                    + " 小时计入工时。</p>"
                            : "<p>管理员未同意您「不接受当前打回安排」的申请，任务继续进行中；请按打回说明完成交付后可再次提交审核。</p>";
            appendTimeline(taskId, TaskTimelineEventType.ADMIN_DENY_EMPLOYEE_REJECT, pend, rrSnap);
        } else {
            t.setStatus(TaskStatus.PENDING_ACCEPT);
            t.setRejectReason(null);
        }
        taskMapper.updateById(t);
        String tail =
                approve
                        ? "任务已取消"
                        : (fromRework
                                ? "管理员未同意本次申请，任务已回到「进行中」，请继续处理并提交审核"
                                : "请重新处理任务");
        notificationService.notifyUser(t.getUserId(), "驳回审批结果", tail, "TASK", t.getId());
        return t;
    }

    /** 管理员审批通过时实际顺延的分钟数：1 分钟～7 天 */
    private static int clampAdminApprovedMinutes(Integer minutes) {
        int m = minutes == null ? 0 : minutes;
        return Math.min(7 * 24 * 60, Math.max(1, m));
    }

    /**
     * 员工申请延期：不携带具体分钟数（占位 0）；每人最多成功延期 2 次（按审批通过次数计）。
     * 实际延长时长由管理员在审批时选择 15 / 30 分钟或自定义。
     */
    @Transactional
    public Task requestDelay(Long taskId, Long uid, Integer ignoredRequestedMinutes) {
        Task t = get(taskId);
        assertAssignee(t, uid);
        if (TaskStatus.EXPIRED.equals(t.getStatus())) {
            throw new BusinessException("任务已过期，无法申请延期");
        }
        if (t.getDelayCount() != null && t.getDelayCount() >= 2) {
            throw new BusinessException("延期次数已达上限（共 2 次）");
        }
        if (!TaskStatus.IN_PROGRESS.equals(t.getStatus()) && !TaskStatus.SENT_BACK.equals(t.getStatus())) {
            throw new BusinessException("当前状态不可申请延期");
        }
        if (t.getPendingDelayMinutes() != null) {
            throw new BusinessException("已有延期申请待审批，请等待管理员处理");
        }
        t.setPendingDelayMinutes(0);
        taskMapper.updateById(t);
        notifyAnyAdmin(
                "员工申请任务延期",
                "任务「" + t.getTitle() + "」申请延长提交截止，待您审批并设定延长时间",
                "TASK_DELAY_REQUEST",
                t.getId());
        return t;
    }

    @Transactional
    public Task approveDelayRequest(Long taskId, boolean approve, Integer approvedMinutes) {
        assertAdmin();
        Task t = get(taskId);
        if (t.getPendingDelayMinutes() == null) {
            throw new BusinessException("当前没有待审批的延期申请");
        }
        if (approve) {
            if (approvedMinutes == null || approvedMinutes <= 0) {
                throw new BusinessException("通过延期时必须指定延长分钟数");
            }
            int m = clampAdminApprovedMinutes(approvedMinutes);
            int dc = (t.getDelayCount() == null ? 0 : t.getDelayCount()) + 1;
            t.setDelayCount(dc);
            if (t.getSubmitDeadline() != null) {
                t.setSubmitDeadline(t.getSubmitDeadline().plusMinutes(m));
            } else {
                t.setSubmitDeadline(LocalDateTime.now().plusMinutes(m));
            }
            t.setPendingDelayMinutes(null);
            t.setDeadlineRemindSent(false);
            taskMapper.updateById(t);
            notificationService.notifyUser(
                    t.getUserId(),
                    "延期已通过",
                    "管理员已同意延长提交截止 " + m + " 分钟",
                    "TASK_DELAY",
                    t.getId());
        } else {
            t.setPendingDelayMinutes(null);
            taskMapper.updateById(t);
            notificationService.notifyUser(
                    t.getUserId(),
                    "延期未通过",
                    "管理员未同意本次延期申请，请按原截止时间安排",
                    "TASK_DELAY",
                    t.getId());
        }
        return t;
    }

    @Transactional
    public Task resume(Long taskId, Long uid) {
        Task t = get(taskId);
        assertAssignee(t, uid);
        if (TaskStatus.EXPIRED.equals(t.getStatus())) {
            throw new BusinessException("任务已过期，无法继续");
        }
        if (!TaskStatus.SENT_BACK.equals(t.getStatus())) {
            throw new BusinessException("仅打回状态可继续");
        }
        t.setStatus(TaskStatus.IN_PROGRESS);
        t.setStartTime(LocalDateTime.now());
        t.setDeliveryContent(null);
        t.setPendingDelayMinutes(null);
        taskMapper.updateById(t);
        taskFileMapper.delete(
                new LambdaQueryWrapper<TaskFile>()
                        .eq(TaskFile::getTaskId, taskId)
                        .isNull(TaskFile::getTimelineEventId));
        appendTimeline(
                taskId,
                TaskTimelineEventType.EMPLOYEE_RESUME,
                "<p>员工已继续执行返工，可重新填写交付说明。</p>",
                t.getReworkRound());
        return t;
    }

    @Transactional
    public TaskFile attach(Long taskId, Long uid, String hash, String fileType, String originalName, long size) {
        Task t = get(taskId);
        assertAssignee(t, uid);
        if (TaskStatus.EXPIRED.equals(t.getStatus())) {
            throw new BusinessException("任务已过期，无法上传附件");
        }
        if (!TaskStatus.IN_PROGRESS.equals(t.getStatus())) {
            throw new BusinessException("仅进行中可上传本次交付附件");
        }
        if (hash == null || hash.isBlank()) {
            throw new BusinessException("附件 hash 无效");
        }
        FileStorageDedup ded = fileStorageDedupMapper.selectById(hash);
        if (ded == null) {
            throw new BusinessException("附件未上传或 hash 无效");
        }
        String ft = fileType != null && !fileType.isBlank() ? fileType : "FILE";
        if (!List.of("FILE", "VIDEO").contains(ft)) {
            throw new BusinessException("fileType 须为 FILE 或 VIDEO");
        }
        TaskFile tf = new TaskFile();
        tf.setTaskId(taskId);
        tf.setTimelineEventId(null);
        tf.setFileType(ft);
        tf.setFileHash(ded.getFileHash());
        tf.setObjectKey(ded.getObjectKey());
        tf.setOriginalName(originalName);
        tf.setFileSize(size);
        tf.setCreatedAt(LocalDateTime.now());
        taskFileMapper.insert(tf);
        return tf;
    }

    /** 删除未提交绑定的草稿附件 */
    @Transactional
    public void deleteDraftAttachment(Long taskId, Long fileId, Long uid) {
        Task t = get(taskId);
        assertAssignee(t, uid);
        if (!TaskStatus.IN_PROGRESS.equals(t.getStatus())) {
            throw new BusinessException("当前状态不可删除草稿附件");
        }
        TaskFile f = taskFileMapper.selectById(fileId);
        if (f == null || !taskId.equals(f.getTaskId())) {
            throw new BusinessException("附件不存在");
        }
        if (f.getTimelineEventId() != null) {
            throw new BusinessException("已提交的交付附件不可删除");
        }
        taskFileMapper.deleteById(fileId);
    }

    private static boolean hasMeaningfulDeliveryText(String html) {
        if (html == null || html.isBlank()) {
            return false;
        }
        String t = html.replaceAll("<[^>]+>", " ").replace("&nbsp;", " ").trim();
        return !t.isEmpty();
    }

    @Transactional
    public Task submitForReview(Long taskId, Long uid, String deliveryHtml) {
        Task t = get(taskId);
        assertAssignee(t, uid);
        if (TaskStatus.EXPIRED.equals(t.getStatus())) {
            throw new BusinessException("任务已过期，无法提交");
        }
        if (!TaskStatus.IN_PROGRESS.equals(t.getStatus())) {
            throw new BusinessException("仅进行中可提交审核");
        }
        if (!hasMeaningfulDeliveryText(deliveryHtml)) {
            throw new BusinessException("请填写交付说明后再提交");
        }
        int rrSnap = t.getReworkRound() == null ? 0 : t.getReworkRound();
        t.setDeliveryContent(deliveryHtml != null ? deliveryHtml : "");
        t.setStatus(TaskStatus.PENDING_REVIEW);
        t.setEndTime(LocalDateTime.now());
        taskMapper.updateById(t);
        Long eventId = appendTimeline(taskId, TaskTimelineEventType.DELIVERY_SUBMIT, t.getDeliveryContent(), rrSnap);
        bindDraftFilesToTimelineEvent(taskId, eventId);
        notifyAnyAdmin("任务待审核", "任务 " + t.getTitle() + " 已提交", "TASK_REVIEW", t.getId());
        return t;
    }

    /**
     * 员工撤回待审核的交付：回到进行中，删除本次提交产生的时间线事件（附件随外键置回草稿），并删除管理员「待审核」通知。
     */
    @Transactional
    public Task withdrawSubmission(Long taskId, Long uid) {
        Task t = get(taskId);
        assertAssignee(t, uid);
        if (!TaskStatus.PENDING_REVIEW.equals(t.getStatus())) {
            throw new BusinessException("仅待审核时可撤回提交");
        }
        TaskTimelineEvent lastSubmit =
                taskTimelineEventMapper.selectOne(
                        new LambdaQueryWrapper<TaskTimelineEvent>()
                                .eq(TaskTimelineEvent::getTaskId, taskId)
                                .eq(TaskTimelineEvent::getEventType, TaskTimelineEventType.DELIVERY_SUBMIT)
                                .orderByDesc(TaskTimelineEvent::getId)
                                .last("LIMIT 1"));
        if (lastSubmit != null) {
            taskTimelineEventMapper.deleteById(lastSubmit.getId());
        }
        t.setStatus(TaskStatus.IN_PROGRESS);
        t.setEndTime(null);
        t.setPendingLogHours(null);
        taskMapper.updateById(t);
        notificationService.deleteByRefIdAndType(taskId, "TASK_REVIEW");
        return t;
    }

    @Transactional
    public Task approveReview(Long taskId) {
        assertAdmin();
        Task t = get(taskId);
        if (!TaskStatus.PENDING_REVIEW.equals(t.getStatus())) {
            throw new BusinessException("状态不是待审核");
        }
        BigDecimal hours = t.getPendingLogHours() != null ? t.getPendingLogHours() : computeHours(t);
        t.setPendingLogHours(null);
        boolean isRework = t.getReworkRound() != null && t.getReworkRound() > 0;
        WorkLog wl = new WorkLog();
        wl.setTaskId(taskId);
        wl.setUserId(t.getUserId());
        wl.setActualHours(hours);
        wl.setIsRework(isRework);
        wl.setRemark(isRework ? "审核通过（返工段）" : "审核通过");
        wl.setCreatedAt(LocalDateTime.now());
        workLogMapper.insert(wl);

        t.setStatus(TaskStatus.COMPLETED);
        taskMapper.updateById(t);

        User u = userMapper.selectById(t.getUserId());
        if (u != null) {
            int ns = Math.min(100, u.getLevelScore() + 5);
            u.setLevelScore(ns);
            userMapper.updateById(u);
        }
        notificationService.notifyUser(t.getUserId(), "任务已通过", "任务已完成，工时已计入", "TASK_DONE", t.getId());
        int rrFinal = t.getReworkRound() == null ? 0 : t.getReworkRound();
        appendTimeline(
                taskId,
                TaskTimelineEventType.ADMIN_APPROVE,
                "<p>管理员审核通过，任务已完成并计入工时。</p>",
                rrFinal);
        return t;
    }

    /**
     * 从「待审核」打回：照常进入已打回。
     * 从「已完成」打回：撤销最近一次审核通过产生的工时记录，并收回当时给予的 5 分等级分（不低于 0），再进入已打回。
     */
    @Transactional
    public Task sendBack(Long taskId, String reason, LocalDateTime reworkDeadline, BigDecimal nextApproveHours) {
        assertAdmin();
        Task t = get(taskId);
        boolean fromCompleted = TaskStatus.COMPLETED.equals(t.getStatus());
        if (!TaskStatus.PENDING_REVIEW.equals(t.getStatus()) && !fromCompleted) {
            throw new BusinessException("仅待审核或已完成的任务可打回");
        }
        if (fromCompleted) {
            revokeLatestCompletionWorklogAndScore(t);
        }
        t.setStatus(TaskStatus.SENT_BACK);
        t.setRejectReason(reason);
        t.setReworkDeadline(reworkDeadline != null ? reworkDeadline : LocalDateTime.now().plusDays(7));
        t.setStartTime(null);
        t.setEndTime(null);
        int rr = (t.getReworkRound() == null ? 0 : t.getReworkRound()) + 1;
        t.setReworkRound(rr);
        t.setDeliveryContent(null);
        t.setPendingDelayMinutes(null);
        t.setPendingLogHours(nextApproveHours);
        taskMapper.updateById(t);
        appendTimeline(taskId, TaskTimelineEventType.ADMIN_SEND_BACK, reason != null ? reason : "", rr);
        String hoursTail =
                nextApproveHours != null
                        ? " 管理员已约定：您本轮返工在审核通过后将按 "
                                + nextApproveHours.stripTrailingZeros().toPlainString()
                                + " 小时计入工时（接受打回即表示知晓；不填则仍按起止时间推算）。"
                        : "";
        notificationService.notifyUser(
                t.getUserId(),
                "任务已打回",
                (fromCompleted
                                ? "管理员将已完成的任务打回，请按新要求返工；原计入工时已撤销。"
                                : "管理员已打回任务，请按新要求返工。")
                        + hoursTail,
                "TASK_BACK",
                t.getId());
        return t;
    }

    /** 与 {@link #approveReview} 形成一对：删除该任务下最新一条工时日志，并扣回完成时加的 5 分（最低 0）。 */
    private void revokeLatestCompletionWorklogAndScore(Task t) {
        WorkLog last =
                workLogMapper.selectOne(
                        new LambdaQueryWrapper<WorkLog>()
                                .eq(WorkLog::getTaskId, t.getId())
                                .orderByDesc(WorkLog::getId)
                                .last("LIMIT 1"));
        if (last != null) {
            workLogMapper.deleteById(last.getId());
        }
        User u = userMapper.selectById(t.getUserId());
        if (u != null) {
            int s = u.getLevelScore() == null ? 0 : u.getLevelScore();
            u.setLevelScore(Math.max(0, s - 5));
            userMapper.updateById(u);
        }
    }

    private BigDecimal computeHours(Task t) {
        if (t.getStartTime() == null || t.getEndTime() == null) {
            return BigDecimal.valueOf(0.1);
        }
        long minutes = ChronoUnit.MINUTES.between(t.getStartTime(), t.getEndTime());
        return BigDecimal.valueOf(minutes).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    /** 与员工端相同的截止倒计时规则；管理员查看任务详情时也可调用 */
    public Map<String, Object> remainInfo(Long taskId, Long uid) {
        Task t = get(taskId);
        assertCanView(taskId, uid);
        Map<String, Object> m = new HashMap<>();
        if (TaskStatus.EXPIRED.equals(t.getStatus())) {
            m.put("secondsToDeadline", null);
            m.put("warn15Min", false);
            return m;
        }
        if (t.getSubmitDeadline() == null) {
            m.put("secondsToDeadline", null);
            m.put("warn15Min", false);
            return m;
        }
        /* 仅「仍需员工在截止前交付」的阶段显示倒计时，不用 endTime 判断（避免脏数据导致进行中仍返回 null） */
        String st = t.getStatus();
        if (TaskStatus.COMPLETED.equals(st)
                || TaskStatus.CANCELLED.equals(st)
                || TaskStatus.PENDING_REVIEW.equals(st)) {
            m.put("secondsToDeadline", null);
            m.put("warn15Min", false);
            return m;
        }
        long sec = ChronoUnit.SECONDS.between(LocalDateTime.now(), t.getSubmitDeadline());
        m.put("secondsToDeadline", Math.max(0, sec));
        m.put("warn15Min", sec > 0 && sec <= 900);
        return m;
    }

    /**
     * 定时处理：先标记超时任务，再发送「距截止不足 15 分钟」提醒（员工 + 全员管理员各一条）。
     */
    @Transactional
    public void runScheduledMaintenance() {
        expireOverdueTasks();
        sendDeadlineReminderNotifications();
    }

    @Transactional
    public void expireOverdueTasks() {
        LocalDateTime now = LocalDateTime.now();
        List<Task> list = taskMapper.selectList(
                new LambdaQueryWrapper<Task>()
                        .in(
                                Task::getStatus,
                                TaskStatus.PENDING_ACCEPT,
                                TaskStatus.IN_PROGRESS,
                                TaskStatus.SENT_BACK)
                        .isNotNull(Task::getSubmitDeadline)
                        .lt(Task::getSubmitDeadline, now)
                        .isNull(Task::getPendingDelayMinutes));
        for (Task t : list) {
            t.setStatus(TaskStatus.EXPIRED);
            taskMapper.updateById(t);
            notificationService.notifyUser(
                    t.getUserId(),
                    "任务已过期",
                    "您未在提交截止前完成任务或未在等待中的延期审批下完成，任务已自动结束，不记录工时。",
                    "TASK_EXPIRED",
                    t.getId());
            notificationService.notifyAllAdmins(
                    "任务已过期",
                    "任务「" + t.getTitle() + "」已因超时未提交且无在审延期，标记为已过期。",
                    "TASK_EXPIRED",
                    t.getId());
        }
    }

    @Transactional
    public void sendDeadlineReminderNotifications() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime within = now.plusMinutes(15);
        List<Task> list = taskMapper.selectList(
                new LambdaQueryWrapper<Task>()
                        .in(Task::getStatus, TaskStatus.IN_PROGRESS, TaskStatus.SENT_BACK)
                        .isNotNull(Task::getSubmitDeadline)
                        .gt(Task::getSubmitDeadline, now)
                        .le(Task::getSubmitDeadline, within)
                        .and(w -> w.isNull(Task::getDeadlineRemindSent).or().eq(Task::getDeadlineRemindSent, false)));
        for (Task t : list) {
            t.setDeadlineRemindSent(true);
            taskMapper.updateById(t);
            notificationService.notifyUser(
                    t.getUserId(),
                    "任务即将截止",
                    "您的任务「" + t.getTitle() + "」距提交截止不足 15 分钟，请尽快提交或申请延期。",
                    "TASK_DEADLINE_SOON",
                    t.getId());
            notificationService.notifyAllAdmins(
                    "任务即将截止",
                    "员工任务「" + t.getTitle() + "」距提交截止不足 15 分钟，请关注。",
                    "TASK_DEADLINE_SOON",
                    t.getId());
        }
    }
}
