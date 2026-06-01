package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.workhours.common.BusinessException;
import com.workhours.constant.Roles;
import com.workhours.constant.TaskTerminationKind;
import com.workhours.constant.TaskTerminationRequestStatus;
import com.workhours.constant.TaskTimelineEventType;
import com.workhours.constant.TaskStatus;
import com.workhours.constant.WorkbenchPeriod;
import com.workhours.dto.SendBackUndoSnapshot;
import com.workhours.entity.*;
import com.workhours.mapper.*;
import com.workhours.util.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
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
    private final TaskTerminationRequestMapper taskTerminationRequestMapper;
    private final ObjectMapper objectMapper;

    public Map<String, Object> toVo(Task t) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", t.getId());
        m.put("title", t.getTitle());
        m.put("projectId", t.getProjectId());
        m.put("assigneeId", t.getUserId());
        Project p = projectMapper.selectById(t.getProjectId());
        User u = userMapper.selectById(t.getUserId());
        m.put("projectName", p != null ? p.getTitle() : null);
        m.put("assigneeName", u != null ? u.effectiveDisplayName() : null);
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
        m.put("negotiationBaselineHours", resolveNegotiationBaselineHours(t));
        m.put("initialWorkHours", computeFirstWorklogHoursForTask(t.getId()));
        m.put("projectSettlementWorkHours", computeLastCompletedWorkHours(t.getProjectId()));
        m.put(
                "undoSendBackAvailable",
                TaskStatus.SENT_BACK.equals(t.getStatus())
                        && t.getSendBackUndoSnapshot() != null
                        && !t.getSendBackUndoSnapshot().isBlank());
        m.put("lastAdminSendBackContent", t.getLastAdminSendBackContent());
        m.put("adminDirectCancelRemark", t.getAdminDirectCancelRemark());
        return m;
    }

    /**
     * 该任务下按时间第一条工时记录的入账小时（无记录则为 null）。接口字段名历史原因仍为 initialWorkHours，勿与「分配时初次工时」（stdWorkHour 快照）混淆。
     */
    public BigDecimal computeFirstWorklogHoursForTask(Long taskId) {
        if (taskId == null) {
            return null;
        }
        WorkLog first =
                workLogMapper.selectOne(
                        new LambdaQueryWrapper<WorkLog>()
                                .eq(WorkLog::getTaskId, taskId)
                                .orderByAsc(WorkLog::getId)
                                .last("LIMIT 1"));
        return first != null ? first.getActualHours() : null;
    }

    /**
     * 项目维度「最后完成入账工时」（实际结算）：该项目下所有已完成任务的工时记录中 id 最大一条的 actualHours。
     * 与 refreshProjectLastCompletedWorkHours 写入 projects.last_completed_work_hours 的规则一致，不依赖缓存字段是否已刷新。
     */
    public BigDecimal computeLastCompletedWorkHours(Long projectId) {
        if (projectId == null) {
            return null;
        }
        Project proj = projectMapper.selectById(projectId);
        if (proj == null) {
            return null;
        }
        List<Long> completedTaskIds =
                taskMapper
                        .selectList(
                                new LambdaQueryWrapper<Task>()
                                        .eq(Task::getProjectId, projectId)
                                        .eq(Task::getStatus, TaskStatus.COMPLETED)
                                        .select(Task::getId))
                        .stream()
                        .map(Task::getId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toList());
        if (completedTaskIds.isEmpty()) {
            return null;
        }
        List<WorkLog> logs =
                workLogMapper.selectList(
                        new LambdaQueryWrapper<WorkLog>()
                                .in(WorkLog::getTaskId, completedTaskIds)
                                .orderByDesc(WorkLog::getId));
        for (WorkLog wl : logs) {
            if (wl.getActualHours() != null && wl.getActualHours().compareTo(BigDecimal.ZERO) > 0) {
                return wl.getActualHours();
            }
        }
        return logs.isEmpty() ? null : logs.get(0).getActualHours();
    }

    public Map<Long, BigDecimal> batchComputeLastCompletedWorkHours(Set<Long> projectIds) {
        Map<Long, BigDecimal> out = new HashMap<>();
        if (projectIds == null || projectIds.isEmpty()) {
            return out;
        }
        for (Long pid : projectIds) {
            if (pid != null) {
                out.put(pid, computeLastCompletedWorkHours(pid));
            }
        }
        return out;
    }

    /**
     * 与审核入账口径一致：pending_log_hours &gt; 标准工时快照 &gt; 项目标准工时 &gt;
     * 最近一条<strong>正数</strong>工时记录（起止时间折算等历史入账）&gt; 0.1。
     */
    public BigDecimal resolveNegotiationBaselineHours(Task task) {
        if (task.getPendingLogHours() != null) {
            return task.getPendingLogHours();
        }
        BigDecimal agreed = latestConfirmedNegotiationNewHours(task.getId());
        if (agreed != null) {
            return agreed;
        }
        if (task.getStdWorkHourSnapshot() != null
                && task.getStdWorkHourSnapshot().compareTo(BigDecimal.ZERO) > 0) {
            return task.getStdWorkHourSnapshot();
        }
        Project p = projectMapper.selectById(task.getProjectId());
        if (p != null && p.getStdWorkHour() != null && p.getStdWorkHour().compareTo(BigDecimal.ZERO) > 0) {
            return p.getStdWorkHour();
        }
        List<WorkLog> wls =
                workLogMapper.selectList(
                        new LambdaQueryWrapper<WorkLog>()
                                .eq(WorkLog::getTaskId, task.getId())
                                .orderByDesc(WorkLog::getId)
                                .last("LIMIT 20"));
        for (WorkLog wl : wls) {
            if (wl.getActualHours() != null && wl.getActualHours().compareTo(BigDecimal.ZERO) > 0) {
                return wl.getActualHours();
            }
        }
        return new BigDecimal("0.1");
    }

    /**
     * 最近一条已达成（CONFIRMED）的工时协商单中的新约定小时；在 {@code pending_log_hours} 丢失时仍能与「协商中心」一致入账。
     */
    private BigDecimal latestConfirmedNegotiationNewHours(Long taskId) {
        if (taskId == null) {
            return null;
        }
        WorkHourAdjustment a =
                workHourAdjustmentMapper.selectOne(
                        new LambdaQueryWrapper<WorkHourAdjustment>()
                                .eq(WorkHourAdjustment::getTaskId, taskId)
                                .eq(WorkHourAdjustment::getStatus, "CONFIRMED")
                                .orderByDesc(WorkHourAdjustment::getId)
                                .last("LIMIT 1"));
        if (a == null || a.getNewHours() == null || a.getNewHours().compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        return a.getNewHours();
    }

    /**
     * 审核通过写入 work_log 的小时数：
     * <ul>
     *   <li>已确认协商写入的 {@code pending_log_hours} 优先；</li>
     *   <li>否则取该任务最近一条已确认（CONFIRMED）工时协商单中的新约定小时（防止打回/历史数据导致 pending 被清空后仍按旧快照入账）；</li>
     *   <li>否则以<strong>合同口径</strong>入账：分配时标准工时快照 &gt; 当前项目标准工时；</li>
     *   <li>仅当项目与快照均无有效标准工时时，再按起止时间折算；仍无效则 0.1。</li>
     * </ul>
     */
    public BigDecimal resolveHoursToBookOnApproval(Task t) {
        if (t.getPendingLogHours() != null) {
            return t.getPendingLogHours();
        }
        BigDecimal fromNegotiation = latestConfirmedNegotiationNewHours(t.getId());
        if (fromNegotiation != null) {
            return fromNegotiation;
        }
        if (t.getStdWorkHourSnapshot() != null
                && t.getStdWorkHourSnapshot().compareTo(BigDecimal.ZERO) > 0) {
            return t.getStdWorkHourSnapshot();
        }
        Project p = projectMapper.selectById(t.getProjectId());
        if (p != null && p.getStdWorkHour() != null && p.getStdWorkHour().compareTo(BigDecimal.ZERO) > 0) {
            return p.getStdWorkHour();
        }
        BigDecimal byDuration = computeHours(t);
        if (byDuration != null && byDuration.compareTo(BigDecimal.ZERO) > 0) {
            return byDuration;
        }
        return new BigDecimal("0.1");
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
     * 员工端列表/详情：不暴露项目数据库 id 等，仅展示业务序号与项目名称、分配时初次工时快照等。
     */
    public Map<String, Object> toEmployeeVo(Task t) {
        Map<String, Object> m = toVo(t);
        m.remove("projectId");
        m.remove("assigneeId");
        m.remove("assigneeName");
        m.remove("lastAdminSendBackContent");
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
        TaskTerminationRequest pend = getPendingTerminationForTask(t.getId());
        if (pend != null) {
            m.put("pendingTerminationRequest", taskTerminationRequestToMap(pend));
        }
        return m;
    }

    /**
     * 将时间线事件类型规范为可写入库表的短串：旧 JAR 曾写入 34 字符的 {@code ADMIN_AGREE_EMPLOYEE_REFUSE_REWORK}，超出 {@code VARCHAR(32)}。
     */
    private static String normalizeTimelineEventTypeForStorage(String eventType) {
        if (eventType == null) {
            return null;
        }
        if ("ADMIN_AGREE_EMPLOYEE_REFUSE_REWORK".equals(eventType)) {
            return TaskTimelineEventType.ADMIN_AGREE_EMPLOYEE_REFUSE_REWORK;
        }
        return eventType;
    }

    /** 与 {@link TaskTimelineEventType#EVENT_TYPE_DB_MAX_LEN} 一致；防异常长串。 */
    private static String safeEventTypeForInsert(String t) {
        if (t == null) {
            return null;
        }
        if (t.length() > TaskTimelineEventType.EVENT_TYPE_DB_MAX_LEN) {
            return t.substring(0, TaskTimelineEventType.EVENT_TYPE_DB_MAX_LEN);
        }
        return t;
    }

    private Long appendTimeline(Long taskId, String eventType, String contentHtml, Integer reworkRound) {
        TaskTimelineEvent e = new TaskTimelineEvent();
        e.setTaskId(taskId);
        e.setEventType(safeEventTypeForInsert(normalizeTimelineEventTypeForStorage(eventType)));
        e.setContentHtml(contentHtml);
        e.setReworkRound(reworkRound);
        e.setCreatedAt(LocalDateTime.now());
        taskTimelineEventMapper.insert(e);
        return e.getId();
    }

    /** 工时协商达成一致后写入任务时间线（供 {@link WorkHourAdjustmentService} 调用）。 */
    public void appendNegotiationSettledTimeline(Long taskId, String contentHtml, Integer reworkRound) {
        if (taskId == null) {
            return;
        }
        appendTimeline(taskId, TaskTimelineEventType.WORKHOUR_NEGOTIATION_SETTLED, contentHtml, reworkRound);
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
        x.put("objectKey", f.getObjectKey());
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

    public Page<Task> page(
            int page,
            int size,
            Long projectId,
            Long assigneeId,
            String status,
            String keyword,
            String projectKeyword,
            Boolean activeOnly,
            Boolean negotiationPick,
            String sortBy,
            String sortOrder,
            String createdFrom,
            String createdTo
    ) {
        LambdaQueryWrapper<Task> q = new LambdaQueryWrapper<>();
        if (projectId != null) {
            q.eq(Task::getProjectId, projectId);
        }
        if (assigneeId != null) {
            q.eq(Task::getUserId, assigneeId);
        }
        if (Boolean.TRUE.equals(negotiationPick)) {
            /* 工时协商选任务：除已取消、已过期外均可选（含待接受、待审核等） */
            q.notIn(Task::getStatus, TaskStatus.CANCELLED, TaskStatus.EXPIRED);
        } else if (Boolean.TRUE.equals(activeOnly)) {
            q.notIn(
                    Task::getStatus,
                    TaskStatus.COMPLETED,
                    TaskStatus.EXPIRED,
                    TaskStatus.CANCELLED);
        } else if (status != null && !status.isBlank()) {
            q.eq(Task::getStatus, status);
        }
        if (keyword != null && !keyword.isBlank()) {
            String kw = keyword.trim();
            q.and(
                    w -> {
                        w.like(Task::getTitle, kw);
                        if (kw.matches("^\\d{1,18}$")) {
                            try {
                                long id = Long.parseLong(kw);
                                if (id > 0) {
                                    w.or().eq(Task::getId, id);
                                }
                            } catch (NumberFormatException ignored) {
                                // ignore
                            }
                        }
                    });
        }
        if (projectKeyword != null && !projectKeyword.isBlank()) {
            List<Project> plist =
                    projectMapper.selectList(
                            new LambdaQueryWrapper<Project>().like(Project::getTitle, projectKeyword));
            List<Long> pids = plist.stream().map(Project::getId).collect(Collectors.toList());
            if (pids.isEmpty()) {
                q.eq(Task::getId, -1L);
            } else {
                q.in(Task::getProjectId, pids);
            }
        }
        applyCreatedAtRange(q, createdFrom, createdTo);
        applyTaskListSort(q, sortBy, sortOrder);
        return taskMapper.selectPage(new Page<>(page, size), q);
    }

    /** createdFrom / createdTo：yyyy-MM-dd，按创建日期自然日闭区间；格式非法则忽略该条件 */
    private void applyCreatedAtRange(LambdaQueryWrapper<Task> q, String createdFrom, String createdTo) {
        try {
            if (createdFrom != null && !createdFrom.isBlank()) {
                LocalDate d = LocalDate.parse(createdFrom.trim());
                q.ge(Task::getCreatedAt, d.atStartOfDay());
            }
            if (createdTo != null && !createdTo.isBlank()) {
                LocalDate d = LocalDate.parse(createdTo.trim());
                q.lt(Task::getCreatedAt, d.plusDays(1).atStartOfDay());
            }
        } catch (Exception ignored) {
            // 非法日期不参与筛选
        }
    }

    /**
     * sortBy 为空：按系统配置的状态优先级升序；sortBy 为 status：同级按 sortOrder 升/降序；
     * 其余：title / id / createdAt / stdWorkHour / projectId。
     */
    private void applyTaskListSort(LambdaQueryWrapper<Task> q, String sortBy, String sortOrder) {
        boolean asc = sortOrder != null && "asc".equalsIgnoreCase(sortOrder.trim());
        String dir = asc ? "ASC" : "DESC";
        String sb = sortBy == null ? "" : sortBy.trim();
        if (sb.isEmpty()) {
            applyTaskStatusOrdering(q, true);
            return;
        }
        if ("status".equalsIgnoreCase(sb)) {
            applyTaskStatusOrdering(q, asc);
            return;
        }
        String tie = ", id DESC";
        switch (sb.toLowerCase()) {
            case "title" -> q.last("ORDER BY title " + dir + tie);
            case "id" -> q.last("ORDER BY id " + dir);
            case "createdat" -> q.last("ORDER BY created_at " + dir + tie);
            case "stdworkhour" ->
                    q.last(
                            "ORDER BY (std_work_hour_snapshot IS NULL) ASC, std_work_hour_snapshot "
                                    + dir
                                    + tie);
            case "projectid" -> q.last("ORDER BY project_id " + dir + tie);
            case "projecttitle" ->
                    q.last(
                            "ORDER BY (SELECT p.title FROM projects p WHERE p.id = tasks.project_id) "
                                    + dir
                                    + tie);
            default         -> applyTaskStatusOrdering(q, true);
        }
    }

    /** @param asc true：配置的「靠前」状态在前；false：倒序 */
    private void applyTaskStatusOrdering(LambdaQueryWrapper<Task> q, boolean asc) {
        String dir = asc ? "ASC" : "DESC";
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
                            + "ELSE 50 END "
                            + dir
                            + ", id DESC");
            return;
        }
        String fieldArgs = order.stream()
                .map(s -> "'" + s.replace("\\", "\\\\").replace("'", "''") + "'")
                .collect(Collectors.joining(", "));
        String sql = "ORDER BY CASE WHEN FIELD(`status`, " + fieldArgs + ") = 0 THEN 999 ELSE FIELD(`status`, "
                + fieldArgs + ") END " + dir + ", id DESC";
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
        if (assigneeChanged && previousAssignee != null && !previousAssignee.equals(t.getUserId())) {
            notificationService.publishMyTasksStale(previousAssignee);
        }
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

    /**
     * 仅待接收：物理删除；已接收须走删除申请。
     */
    @Transactional
    public void delete(Long id) {
        assertAdmin();
        Task toDelete = get(id);
        if (!TaskStatus.PENDING_ACCEPT.equals(toDelete.getStatus())) {
            throw new BusinessException("非待接收任务请发起删除申请，由负责人同意后再删除");
        }
        physicalDeleteTask(id);
    }

    /**
     * 待接收：直接撤为已取消；可选备注、不通知、不入时间线。
     * 已接收：请使用 {@link #createTerminationRequest(Long, String, String)} 申请撤销。
     */
    @Transactional
    public Task withdrawByAdmin(Long id, String directCancelRemark) {
        assertAdmin();
        Task t = get(id);
        if (!TaskStatus.PENDING_ACCEPT.equals(t.getStatus())) {
            throw new BusinessException("非待接收任务请使用申请撤销，等待负责人同意");
        }
        if (TaskStatus.CANCELLED.equals(t.getStatus())) {
            throw new BusinessException("任务已取消");
        }
        t.setStatus(TaskStatus.CANCELLED);
        if (directCancelRemark != null && !directCancelRemark.isBlank()) {
            t.setAdminDirectCancelRemark(directCancelRemark.trim());
        }
        taskMapper.updateById(t);
        return t;
    }

    /** 物理删除任务行及级联数据（通知由调用方或本方法内处理） */
    @Transactional
    public void physicalDeleteTask(Long id) {
        Task toDelete = taskMapper.selectById(id);
        if (toDelete == null) {
            return;
        }
        notificationService.publishMyTasksStale(toDelete.getUserId());
        notificationService.deleteByRefIdAndType(id, "TASK_TERMINATE_REQUEST");
        workHourAdjustmentMapper.delete(new LambdaQueryWrapper<WorkHourAdjustment>().eq(WorkHourAdjustment::getTaskId, id));
        workLogMapper.delete(new LambdaQueryWrapper<WorkLog>().eq(WorkLog::getTaskId, id));
        taskFileMapper.delete(new LambdaQueryWrapper<TaskFile>().eq(TaskFile::getTaskId, id));
        taskTimelineEventMapper.delete(new LambdaQueryWrapper<TaskTimelineEvent>().eq(TaskTimelineEvent::getTaskId, id));
        taskMapper.deleteById(id);
    }

    public Map<Long, TaskTerminationRequest> findPendingTerminationByTaskIds(Collection<Long> taskIds) {
        if (taskIds == null || taskIds.isEmpty()) {
            return Map.of();
        }
        List<TaskTerminationRequest> list =
                taskTerminationRequestMapper.selectList(
                        new LambdaQueryWrapper<TaskTerminationRequest>()
                                .in(TaskTerminationRequest::getTaskId, taskIds)
                                .eq(TaskTerminationRequest::getStatus, TaskTerminationRequestStatus.PENDING));
        Map<Long, TaskTerminationRequest> m = new HashMap<>();
        for (TaskTerminationRequest r : list) {
            m.putIfAbsent(r.getTaskId(), r);
        }
        return m;
    }

    public void addPendingTerminationToVo(Map<String, Object> m, Long taskId, Map<Long, TaskTerminationRequest> pendingByTask) {
        if (m == null || taskId == null || pendingByTask == null) {
            return;
        }
        TaskTerminationRequest r = pendingByTask.get(taskId);
        if (r != null) {
            m.put("pendingTerminationRequest", taskTerminationRequestToMap(r));
        }
    }

    public Map<String, Object> taskTerminationRequestToMap(TaskTerminationRequest r) {
        Map<String, Object> o = new HashMap<>();
        o.put("id", r.getId());
        o.put("taskId", r.getTaskId());
        o.put("kind", r.getKind());
        o.put("status", r.getStatus());
        o.put("createdAt", r.getCreatedAt());
        o.put("adminReason", r.getAdminReason());
        return o;
    }

    public TaskTerminationRequest getPendingTerminationForTask(long taskId) {
        return taskTerminationRequestMapper.selectOne(
                new LambdaQueryWrapper<TaskTerminationRequest>()
                        .eq(TaskTerminationRequest::getTaskId, taskId)
                        .eq(TaskTerminationRequest::getStatus, TaskTerminationRequestStatus.PENDING)
                        .last("LIMIT 1"));
    }

    private static String formatDateTimeIso(LocalDateTime t) {
        if (t == null) {
            return "—";
        }
        return t.toString().replace('T', ' ');
    }

    @Transactional
    public TaskTerminationRequest createTerminationRequest(Long taskId, String kind, String adminReasonHtml) {
        assertAdmin();
        if (adminReasonHtml == null || adminReasonHtml.isBlank()) {
            throw new BusinessException("请填写申请理由");
        }
        if (!TaskTerminationKind.WITHDRAW.equals(kind) && !TaskTerminationKind.DELETE.equals(kind)) {
            throw new BusinessException("无效的申请类型");
        }
        Task t = get(taskId);
        if (TaskStatus.PENDING_ACCEPT.equals(t.getStatus())) {
            throw new BusinessException("待接收任务请使用直接撤销或删除，无需向负责人申请");
        }
        long pending =
                taskTerminationRequestMapper.selectCount(
                        new LambdaQueryWrapper<TaskTerminationRequest>()
                                .eq(TaskTerminationRequest::getTaskId, taskId)
                                .eq(TaskTerminationRequest::getStatus, TaskTerminationRequestStatus.PENDING));
        if (pending > 0) {
            throw new BusinessException("该任务已有待处理的撤销/删除申请");
        }
        if (TaskTerminationKind.WITHDRAW.equals(kind)) {
            if (TaskStatus.COMPLETED.equals(t.getStatus())
                    || TaskStatus.CANCELLED.equals(t.getStatus())
                    || TaskStatus.EXPIRED.equals(t.getStatus())) {
                throw new BusinessException("当前状态不可申请撤销");
            }
        }
        Project p = projectMapper.selectById(t.getProjectId());
        TaskTerminationRequest r = new TaskTerminationRequest();
        r.setTaskId(taskId);
        r.setKind(kind);
        r.setStatus(TaskTerminationRequestStatus.PENDING);
        r.setAdminId(CurrentUser.id());
        r.setAdminReason(adminReasonHtml);
        r.setAssigneeId(t.getUserId());
        r.setTaskTitleSnapshot(t.getTitle());
        r.setProjectIdSnapshot(t.getProjectId());
        r.setProjectTitleSnapshot(p != null ? p.getTitle() : null);
        r.setCreatedAt(LocalDateTime.now());
        taskTerminationRequestMapper.insert(r);
        int rrSnap = t.getReworkRound() == null ? 0 : t.getReworkRound();
        String kindLabel = TaskTerminationKind.DELETE.equals(kind) ? "删除任务" : "撤销任务（改为已取消）";
        String html =
                "<p><strong>管理员申请："
                        + kindLabel
                        + "</strong></p><p>申请时间："
                        + formatDateTimeIso(r.getCreatedAt())
                        + "</p><div>"
                        + adminReasonHtml
                        + "</div>";
        appendTimeline(taskId, TaskTimelineEventType.ADMIN_TERMINATION_REQUEST, html, rrSnap);
        String titleN = TaskTerminationKind.DELETE.equals(kind) ? "请审批：任务删除申请" : "请审批：任务撤销申请";
        notificationService.notifyUser(
                t.getUserId(),
                titleN,
                "管理员已提交申请，请打开任务处理：" + (t.getTitle() != null ? t.getTitle() : ("任务#" + t.getId())),
                "TASK_TERMINATE_REQUEST",
                t.getId());
        return r;
    }

    /**
     * 负责人对撤销/删除申请的审批。
     *
     * @return 若任务已物理删除则返回空 Map；否则含 task 的 VO 字段
     */
    @Transactional
    public Map<String, Object> respondToTerminationRequest(Long requestId, Long userId, boolean approve, String rejectReasonHtml) {
        User viewer = userMapper.selectById(userId);
        if (viewer == null || !Roles.USER.equals(viewer.getRole())) {
            throw new BusinessException("仅负责人可处理");
        }
        TaskTerminationRequest req = taskTerminationRequestMapper.selectById(requestId);
        if (req == null) {
            throw new BusinessException("申请不存在");
        }
        if (!TaskTerminationRequestStatus.PENDING.equals(req.getStatus())) {
            throw new BusinessException("该申请已处理");
        }
        if (!req.getAssigneeId().equals(userId)) {
            throw new BusinessException("非您名下的任务申请");
        }
        Task t = get(req.getTaskId());
        int rr = t.getReworkRound() == null ? 0 : t.getReworkRound();
        if (!approve) {
            if (rejectReasonHtml == null || rejectReasonHtml.isBlank()) {
                throw new BusinessException("请填写拒绝原因");
            }
            req.setStatus(TaskTerminationRequestStatus.REJECTED);
            req.setResolvedAt(LocalDateTime.now());
            req.setAssigneeResponseReason(rejectReasonHtml);
            taskTerminationRequestMapper.updateById(req);
            String decHtml =
                    "<p><strong>负责人已拒绝</strong>该申请</p><p>处理时间："
                            + formatDateTimeIso(req.getResolvedAt())
                            + "</p><p>拒绝原因：</p><div>"
                            + rejectReasonHtml
                            + "</div>";
            appendTimeline(t.getId(), TaskTimelineEventType.EMPLOYEE_TERMINATION_DECISION, decHtml, rr);
            notificationService.deleteByRefIdAndType(t.getId(), "TASK_TERMINATE_REQUEST");
            notificationService.notifyAllAdmins(
                    "负责人已拒绝撤销/删除申请",
                    "任务 #"
                            + t.getId()
                            + " "
                            + (t.getTitle() != null ? t.getTitle() : "")
                            + " — 已拒绝，任务保留",
                    "TASK_TERMINATE_RESOLVED",
                    t.getId());
            notificationService.publishMyTasksStale(userId);
            Map<String, Object> out = new HashMap<>();
            out.put("task", toEmployeeDetailVo(t));
            out.put("deleted", false);
            return out;
        }
        req.setStatus(TaskTerminationRequestStatus.APPROVED);
        req.setResolvedAt(LocalDateTime.now());
        if (TaskTerminationKind.WITHDRAW.equals(req.getKind())) {
            if (TaskStatus.COMPLETED.equals(t.getStatus())
                    || TaskStatus.CANCELLED.equals(t.getStatus())
                    || TaskStatus.EXPIRED.equals(t.getStatus())) {
                throw new BusinessException("当前状态无法完成撤销");
            }
            t.setStatus(TaskStatus.CANCELLED);
            taskMapper.updateById(t);
            taskTerminationRequestMapper.updateById(req);
            String decHtml =
                    "<p><strong>负责人已同意</strong>撤销申请，任务已取消</p><p>处理时间："
                            + formatDateTimeIso(req.getResolvedAt())
                            + "</p>";
            appendTimeline(t.getId(), TaskTimelineEventType.EMPLOYEE_TERMINATION_DECISION, decHtml, rr);
            notificationService.deleteByRefIdAndType(t.getId(), "TASK_TERMINATE_REQUEST");
            notificationService.notifyAllAdmins(
                    "负责人已同意撤销任务",
                    "任务已取消："
                            + (t.getTitle() != null ? t.getTitle() : ("#" + t.getId())),
                    "TASK_TERMINATE_RESOLVED",
                    t.getId());
            notificationService.notifyUser(
                    t.getUserId(),
                    "任务已按审批撤销",
                    "任务已取消：" + (t.getTitle() != null ? t.getTitle() : ("#" + t.getId())),
                    "TASK_WITHDRAWN",
                    t.getId());
            notificationService.publishMyTasksStale(userId);
            Map<String, Object> out = new HashMap<>();
            out.put("task", toEmployeeDetailVo(t));
            out.put("deleted", false);
            return out;
        }
        if (!TaskTerminationKind.DELETE.equals(req.getKind())) {
            throw new BusinessException("无效的申请类型");
        }
        Long tid = t.getId();
        req.setTaskDeletedAt(LocalDateTime.now());
        taskTerminationRequestMapper.updateById(req);
        notificationService.deleteByRefIdAndType(tid, "TASK_TERMINATE_REQUEST");
        physicalDeleteTask(tid);
        notificationService.notifyAllAdmins(
                "负责人已同意删除任务",
                "任务 #"
                        + tid
                        + " "
                        + (req.getTaskTitleSnapshot() != null ? req.getTaskTitleSnapshot() : "")
                        + " 已物理删除（审计已保留）",
                "TASK_TERMINATE_RESOLVED",
                tid);
        Map<String, Object> out = new HashMap<>();
        out.put("deleted", true);
        out.put("taskId", tid);
        return out;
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
        notificationService.publishMyTasksStale(uid);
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
        notificationService.publishMyTasksStale(t.getUserId());
        return t;
    }

    /**
     * 审批员工对「待接受」或「已打回」的不接受申请。打回后（返工轮次 &gt; 0）：<br>
     * 同意 = 将任务恢复至<strong>该次打回前</strong>状态（同撤销打回逻辑）；<br>
     * 拒绝 = 任务回到「已打回」，可传 {@code usePreviousSendBackMessage} 沿用上次打回说明或 {@code sendBackMessageHtml} 作新打回说明。
     */
    @Transactional
    public Task approveEmployeeReject(
            Long taskId, boolean approve, Boolean usePreviousSendBackMessage, String sendBackMessageHtml) {
        assertAdmin();
        Task t = get(taskId);
        if (!TaskStatus.REJECT_PENDING.equals(t.getStatus())) {
            throw new BusinessException("状态不正确");
        }
        boolean fromRework = t.getReworkRound() != null && t.getReworkRound() > 0;
        if (fromRework && approve) {
            String raw = t.getSendBackUndoSnapshot();
            if (raw == null || raw.isBlank()) {
                throw new BusinessException("无法恢复打回前状态：快照数据已缺失，请联系技术人员");
            }
            applyRestoredStateFromSendBackJson(t, taskId, raw);
            taskMapper.updateById(t);
            notificationService.deleteByRefIdAndType(taskId, "TASK_BACK");
            notificationService.deleteByRefIdAndType(taskId, "TASK_REJECT");
            notificationService.publishNotificationBellRefresh(t.getUserId());
            notificationService.publishMyTasksStale(t.getUserId());
            if (TaskStatus.COMPLETED.equals(t.getStatus())) {
                refreshProjectLastCompletedWorkHours(t.getProjectId());
            }
            notificationService.notifyUser(
                    t.getUserId(),
                    "驳回审批结果",
                    "管理员已同意您的申请，任务已恢复至打回前状态。",
                    "TASK",
                    t.getId());
            return t;
        }
        if (fromRework) {
            boolean usePrev = Boolean.TRUE.equals(usePreviousSendBackMessage);
            if (usePrev) {
                String last = t.getLastAdminSendBackContent();
                if (last == null || last.isBlank()) {
                    throw new BusinessException("无上次打回说明存档，请取消勾选并填写新的打回说明，或先由管理员对任务重新打回一次以生成存档。");
                }
                t.setRejectReason(last);
            } else {
                if (sendBackMessageHtml == null || !hasMeaningfulDeliveryText(sendBackMessageHtml)) {
                    throw new BusinessException("请填写打回说明，或勾选「按上次打回说明」。");
                }
                t.setRejectReason(sendBackMessageHtml);
                t.setLastAdminSendBackContent(sendBackMessageHtml);
            }
            t.setStatus(TaskStatus.SENT_BACK);
            int rrSnap = t.getReworkRound() == null ? 0 : t.getReworkRound();
            String pend =
                    t.getPendingLogHours() != null
                            ? "<p>管理员未同意您「不接受当前打回安排」的申请，任务仍<strong>为已打回</strong>。请按打回说明继续完成；审核通过后将按已约定的 "
                                    + t.getPendingLogHours().stripTrailingZeros().toPlainString()
                                    + " 小时计入工时。</p>"
                            : "<p>管理员未同意您「不接受当前打回安排」的申请，任务仍<strong>为已打回</strong>。请按打回说明继续完成并提交审核。</p>";
            appendTimeline(taskId, TaskTimelineEventType.ADMIN_DENY_EMPLOYEE_REJECT, pend, rrSnap);
            taskMapper.updateById(t);
            notificationService.deleteByRefIdAndType(taskId, "TASK_REJECT");
            notificationService.notifyUser(
                    t.getUserId(),
                    "任务仍按打回处理",
                    "管理员未同意您的不接受打回申请，请按当前打回说明继续返工。",
                    "TASK_BACK",
                    t.getId());
            notificationService.publishMyTasksStale(t.getUserId());
            return t;
        }
        if (approve) {
            t.setStatus(TaskStatus.CANCELLED);
        } else {
            t.setStatus(TaskStatus.PENDING_ACCEPT);
            t.setRejectReason(null);
        }
        taskMapper.updateById(t);
        String tail = approve ? "任务已取消" : "请重新处理任务";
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
        notificationService.publishMyTasksStale(uid);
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
            if (TaskStatus.SENT_BACK.equals(t.getStatus())) {
                t.setReworkDeadline(t.getSubmitDeadline());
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
        t.setSendBackUndoSnapshot(null);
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
        notificationService.publishMyTasksStale(uid);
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
        notificationService.publishMyTasksStale(t.getUserId());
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
        taskMapper.updateById(t);
        notificationService.deleteByRefIdAndType(taskId, "TASK_REVIEW");
        notificationService.publishMyTasksStale(uid);
        return t;
    }

    /**
     * 待审核状态下工时协商达成一致：撤回本次「提交审核」痕迹（删除交付提交时间线、清理待审核通知），
     * 任务回到进行中，由协商逻辑再写入新约定工时。与 {@link #withdrawSubmission} 同属「从待审核退出」类操作。
     */
    @Transactional
    public void stripPendingReviewAfterNegotiation(Long taskId) {
        Task t = get(taskId);
        if (!TaskStatus.PENDING_REVIEW.equals(t.getStatus())) {
            return;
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
        t.setDeliveryContent(null);
        taskMapper.updateById(t);
        notificationService.deleteByRefIdAndType(taskId, "TASK_REVIEW");
        notificationService.publishMyTasksStale(t.getUserId());
    }

    @Transactional
    public Task approveReview(Long taskId) {
        assertAdmin();
        Task t = get(taskId);
        if (!TaskStatus.PENDING_REVIEW.equals(t.getStatus())) {
            throw new BusinessException("状态不是待审核");
        }
        if (Boolean.TRUE.equals(t.getPendingReapproveReuseWorklog())) {
            if (Boolean.TRUE.equals(t.getNegotiationReopenBookPending())) {
                throw new BusinessException("数据状态冲突：同时存在协商改账与保留原入账，请联系管理员处理。");
            }
            WorkLog last =
                    workLogMapper.selectOne(
                            new LambdaQueryWrapper<WorkLog>()
                                    .eq(WorkLog::getTaskId, taskId)
                                    .orderByDesc(WorkLog::getId)
                                    .last("LIMIT 1"));
            if (last == null) {
                throw new BusinessException("未找到已入账工时记录，无法完成审核。请取消「保留原入账」后重试或联系管理员。");
            }
            /* 与「不撤销记录、不新增记录」一致：只保留原 work_log 主键与 created_at；小时数与审核/协商中心一致，不因打回而锁死旧值 */
            BigDecimal hours = resolveHoursToBookOnApproval(t);
            last.setActualHours(hours);
            workLogMapper.updateById(last);
            t.setPendingReapproveReuseWorklog(false);
            t.setPendingLogHours(null);
            t.setStatus(TaskStatus.COMPLETED);
            taskMapper.updateById(t);
            notificationService.notifyUser(
                    t.getUserId(),
                    "任务已通过",
                    "任务已完成；已保持原「记录时间」，入账小时数按当前约定/工时协商执行。",
                    "TASK_DONE",
                    t.getId());
            int rrReuse = t.getReworkRound() == null ? 0 : t.getReworkRound();
            appendTimeline(
                    taskId,
                    TaskTimelineEventType.ADMIN_APPROVE,
                    "<p>管理员审核通过；已保持原记录时间，入账小时数已按当前约定/工时协商更新，未另增一条工时记录。</p>",
                    rrReuse);
            refreshProjectLastCompletedWorkHours(t.getProjectId());
            return t;
        }
        BigDecimal hours = resolveHoursToBookOnApproval(t);
        t.setPendingLogHours(null);
        boolean isRework = t.getReworkRound() != null && t.getReworkRound() > 0;
        if (Boolean.TRUE.equals(t.getNegotiationReopenBookPending())) {
            WorkLog last =
                    workLogMapper.selectOne(
                            new LambdaQueryWrapper<WorkLog>()
                                    .eq(WorkLog::getTaskId, taskId)
                                    .orderByDesc(WorkLog::getId)
                                    .last("LIMIT 1"));
            if (last != null) {
                last.setActualHours(hours);
                workLogMapper.updateById(last);
            } else {
                WorkLog wl = new WorkLog();
                wl.setTaskId(taskId);
                wl.setUserId(t.getUserId());
                wl.setActualHours(hours);
                wl.setIsRework(isRework);
                wl.setRemark(isRework ? "审核通过（返工段）" : "审核通过");
                wl.setCreatedAt(LocalDateTime.now());
                workLogMapper.insert(wl);
            }
            t.setNegotiationReopenBookPending(false);
        } else {
            WorkLog wl = new WorkLog();
            wl.setTaskId(taskId);
            wl.setUserId(t.getUserId());
            wl.setActualHours(hours);
            wl.setIsRework(isRework);
            wl.setRemark(isRework ? "审核通过（返工段）" : "审核通过");
            wl.setCreatedAt(LocalDateTime.now());
            workLogMapper.insert(wl);
        }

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
        refreshProjectLastCompletedWorkHours(t.getProjectId());
        return t;
    }

    /**
     * 按该项目下「已完成任务」的最新一条工时记录刷新展示字段（协商改账后仍以最新 work_log 为准）。
     */
    public void refreshProjectLastCompletedWorkHours(Long projectId) {
        if (projectId == null) {
            return;
        }
        Project proj = projectMapper.selectById(projectId);
        if (proj == null) {
            return;
        }
        proj.setLastCompletedWorkHours(computeLastCompletedWorkHours(projectId));
        projectMapper.updateById(proj);
    }

    /**
     * 从「待审核」打回：照常进入已打回。
     * 从「已完成」打回：默认撤销最近一次审核通过产生的工时记录并扣回 5 分；若 {@code preserveExistingWorklog} 为 true
     * 则保留同一条 work_log 及 {@code created_at}（「记录时间」不新生成），并置 {@link Task#getPendingReapproveReuseWorklog()}；
     * 待再次审核通过时<strong>不另插入</strong>新记录、不重复加分，但会按
     * {@link #resolveHoursToBookOnApproval(com.workhours.entity.Task)} 回写该条 {@code actual_hours}（以工时协商/待入账约定为准）。
     */
    @Transactional
    public Task sendBack(Long taskId, String reason, LocalDateTime reworkDeadline, boolean preserveExistingWorklog) {
        assertAdmin();
        Task t = get(taskId);
        boolean fromCompleted = TaskStatus.COMPLETED.equals(t.getStatus());
        if (!TaskStatus.PENDING_REVIEW.equals(t.getStatus()) && !fromCompleted) {
            throw new BusinessException("仅待审核或已完成的任务可打回");
        }
        boolean keepLog = fromCompleted && preserveExistingWorklog;
        if (keepLog) {
            if (Boolean.TRUE.equals(t.getNegotiationReopenBookPending())) {
                throw new BusinessException("当前任务有待处理的协商改账，请先完成协商；或使用普通打回（将撤销原入账）。");
            }
            Long wlCount =
                    workLogMapper.selectCount(
                            new LambdaQueryWrapper<WorkLog>().eq(WorkLog::getTaskId, taskId));
            if (wlCount == null || wlCount == 0) {
                throw new BusinessException("该任务尚无已入账工时，无法保留原记录，请取消勾选后重试。");
            }
        }
        t.setSendBackUndoSnapshot(serializeSendBackUndoSnapshot(t, fromCompleted, keepLog));
        if (keepLog) {
            t.setPendingReapproveReuseWorklog(true);
        } else {
            if (fromCompleted) {
                revokeLatestCompletionWorklogAndScore(t);
            }
            t.setPendingReapproveReuseWorklog(false);
        }
        t.setStatus(TaskStatus.SENT_BACK);
        t.setRejectReason(reason);
        t.setLastAdminSendBackContent(reason);
        LocalDateTime rd = reworkDeadline != null ? reworkDeadline : LocalDateTime.now().plusDays(7);
        t.setReworkDeadline(rd);
        /* 与返工截止对齐：此后「提交截止」即员工须在此时间前重新提交，避免仍按旧截止被自动判过期 */
        t.setSubmitDeadline(rd);
        t.setStartTime(null);
        t.setEndTime(null);
        int rr = (t.getReworkRound() == null ? 0 : t.getReworkRound()) + 1;
        t.setReworkRound(rr);
        t.setDeliveryContent(null);
        t.setPendingDelayMinutes(null);
        /* 保留 pending_log_hours：已协商的「下次审核入账小时」不因打回而作废，避免仍按分配快照少计 */
        t.setNegotiationReopenBookPending(false);
        String undoSnapJson = t.getSendBackUndoSnapshot();
        taskMapper.updateById(t);
        /*
         * 打回前快照必须落库。此处无条件再写一次，原因：① 部分环境下 updateById 对 MEDIUMTEXT 列不稳定；
         * ② 同一会话内用 get 读回做校验时，可能命中 MyBatis 一级缓存，误判「已持久化」而跳过补写，导致
         * send_back_undo_snapshot 实际仍为空、管理端不显示「撤销打回」。
         */
        if (undoSnapJson != null && !undoSnapJson.isBlank()) {
            taskMapper.update(
                    null,
                    new LambdaUpdateWrapper<Task>()
                            .set(Task::getSendBackUndoSnapshot, undoSnapJson)
                            .eq(Task::getId, taskId));
        }
        appendTimeline(taskId, TaskTimelineEventType.ADMIN_SEND_BACK, reason != null ? reason : "", rr);
        String backBody =
                keepLog
                        ? "管理员将已完成的任务打回，请按新要求返工。原工时记录未撤销，通过审核时仅保持原「记录时间」、不另增一条；入账小时数将按当时约定/工时协商执行。"
                        : fromCompleted
                                ? "管理员将已完成的任务打回，请按新要求返工；原计入工时已撤销。后续入账工时请以工时协商中心约定为准。"
                                : "管理员已打回任务，请按新要求返工。后续入账工时请以工时协商中心约定为准。";
        notificationService.notifyUser(
                t.getUserId(),
                "任务已打回",
                backBody,
                "TASK_BACK",
                t.getId());
        refreshProjectLastCompletedWorkHours(t.getProjectId());
        return t;
    }

    private String serializeSendBackUndoSnapshot(Task t, boolean fromCompleted, boolean keepLog) {
        SendBackUndoSnapshot snap = new SendBackUndoSnapshot();
        snap.setPreviousStatus(t.getStatus());
        snap.setSubmitDeadline(t.getSubmitDeadline());
        snap.setReworkDeadline(t.getReworkDeadline());
        snap.setStartTime(t.getStartTime());
        snap.setEndTime(t.getEndTime());
        snap.setReworkRound(t.getReworkRound());
        snap.setRejectReason(t.getRejectReason());
        snap.setDeliveryContent(t.getDeliveryContent());
        snap.setPendingDelayMinutes(t.getPendingDelayMinutes());
        snap.setPendingLogHours(t.getPendingLogHours());
        snap.setNegotiationReopenBookPending(t.getNegotiationReopenBookPending());
        snap.setPendingReapproveReuseWorklog(t.getPendingReapproveReuseWorklog());
        snap.setDeadlineRemindSent(t.getDeadlineRemindSent());
        boolean deduct = fromCompleted && !keepLog;
        snap.setScoreWasDeducted(deduct);
        if (deduct) {
            WorkLog last =
                    workLogMapper.selectOne(
                            new LambdaQueryWrapper<WorkLog>()
                                    .eq(WorkLog::getTaskId, t.getId())
                                    .orderByDesc(WorkLog::getId)
                                    .last("LIMIT 1"));
            if (last != null) {
                SendBackUndoSnapshot.RevokedWorkLogPayload p = new SendBackUndoSnapshot.RevokedWorkLogPayload();
                p.setUserId(last.getUserId());
                p.setActualHours(last.getActualHours());
                p.setIsRework(last.getIsRework());
                p.setRemark(last.getRemark());
                p.setCreatedAt(last.getCreatedAt());
                snap.setRevokedWorkLog(p);
            }
        }
        try {
            return objectMapper.writeValueAsString(snap);
        } catch (JsonProcessingException e) {
            throw new BusinessException("无法保存撤销打回所需数据");
        }
    }

    /**
     * 将 {@code send_back_undo_snapshot} 应用到任务实体（恢复为打回前：工时/等级分/各字段），并清空快照与「上次打回说明」缓存。
     */
    private void applyRestoredStateFromSendBackJson(Task t, long taskId, String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException("当前没有可撤销的打回记录");
        }
        SendBackUndoSnapshot snap;
        try {
            snap = objectMapper.readValue(raw, SendBackUndoSnapshot.class);
        } catch (JsonProcessingException e) {
            throw new BusinessException("撤销数据已损坏，无法恢复");
        }
        if (!TaskStatus.COMPLETED.equals(snap.getPreviousStatus())
                && !TaskStatus.PENDING_REVIEW.equals(snap.getPreviousStatus())) {
            throw new BusinessException("撤销数据无效");
        }
        if (snap.getRevokedWorkLog() != null) {
            SendBackUndoSnapshot.RevokedWorkLogPayload p = snap.getRevokedWorkLog();
            WorkLog wl = new WorkLog();
            wl.setTaskId(taskId);
            wl.setUserId(p.getUserId());
            wl.setActualHours(p.getActualHours());
            wl.setIsRework(p.getIsRework());
            wl.setRemark(p.getRemark());
            wl.setCreatedAt(p.getCreatedAt());
            workLogMapper.insert(wl);
        }
        if (snap.isScoreWasDeducted()) {
            User u = userMapper.selectById(t.getUserId());
            if (u != null) {
                int s = u.getLevelScore() == null ? 0 : u.getLevelScore();
                u.setLevelScore(Math.min(100, s + 5));
                userMapper.updateById(u);
            }
        }
        t.setStatus(snap.getPreviousStatus());
        t.setSubmitDeadline(snap.getSubmitDeadline());
        t.setReworkDeadline(snap.getReworkDeadline());
        t.setStartTime(snap.getStartTime());
        t.setEndTime(snap.getEndTime());
        t.setReworkRound(snap.getReworkRound());
        t.setRejectReason(snap.getRejectReason());
        t.setDeliveryContent(snap.getDeliveryContent());
        t.setPendingDelayMinutes(snap.getPendingDelayMinutes());
        t.setPendingLogHours(snap.getPendingLogHours());
        t.setNegotiationReopenBookPending(Boolean.TRUE.equals(snap.getNegotiationReopenBookPending()));
        t.setPendingReapproveReuseWorklog(Boolean.TRUE.equals(snap.getPendingReapproveReuseWorklog()));
        t.setDeadlineRemindSent(Boolean.TRUE.equals(snap.getDeadlineRemindSent()));
        t.setSendBackUndoSnapshot(null);
        t.setLastAdminSendBackContent(null);
    }

    /**
     * 管理员撤销最近一次打回：恢复任务与（若曾删除）工时记录、等级分，删除员工 TASK_BACK 通知。
     * 仅当仍为 {@link TaskStatus#SENT_BACK} 且存在快照；员工已「继续返工」则快照已清空，不可撤销。
     */
    @Transactional
    public Task undoSendBack(Long taskId) {
        assertAdmin();
        Task t = get(taskId);
        if (!TaskStatus.SENT_BACK.equals(t.getStatus())) {
            throw new BusinessException("仅已打回状态可撤销打回");
        }
        String raw = t.getSendBackUndoSnapshot();
        if (raw == null || raw.isBlank()) {
            throw new BusinessException("当前没有可撤销的打回记录");
        }
        applyRestoredStateFromSendBackJson(t, taskId, raw);
        taskMapper.updateById(t);
        notificationService.deleteByRefIdAndType(taskId, "TASK_BACK");
        notificationService.publishNotificationBellRefresh(t.getUserId());
        notificationService.publishMyTasksStale(t.getUserId());
        if (TaskStatus.COMPLETED.equals(t.getStatus())) {
            refreshProjectLastCompletedWorkHours(t.getProjectId());
        }
        int rrSnap = t.getReworkRound() == null ? 0 : t.getReworkRound();
        appendTimeline(
                taskId,
                TaskTimelineEventType.ADMIN_UNDO_SEND_BACK,
                "<p>管理员已撤销本次打回，任务状态已恢复至打回前。</p>",
                rrSnap);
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

    /**
     * 进行中：以提交截止为准；已打回未继续前：取提交截止与返工截止中较晚者（兼容历史数据与延期审批仅延长 submit 的情况）。
     */
    private static LocalDateTime deadlineForActiveCountdown(Task t) {
        LocalDateTime s = t.getSubmitDeadline();
        LocalDateTime r = t.getReworkDeadline();
        if (TaskStatus.SENT_BACK.equals(t.getStatus()) && r != null) {
            if (s == null) {
                return r;
            }
            return s.isAfter(r) ? s : r;
        }
        return s;
    }

    /**
     * 自动过期判定用：已打回时须晚于「提交/返工」中较晚的截止时间才过期（避免仅旧 submit 已过期即误判）。
     */
    private static LocalDateTime deadlineForExpiry(Task t) {
        return deadlineForActiveCountdown(t);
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
        LocalDateTime dl = deadlineForActiveCountdown(t);
        if (dl == null) {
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
        long sec = ChronoUnit.SECONDS.between(LocalDateTime.now(), dl);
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
            LocalDateTime eff = deadlineForExpiry(t);
            if (eff == null || !eff.isBefore(now)) {
                continue;
            }
            taskMapper.update(
                    null,
                    new LambdaUpdateWrapper<Task>()
                            .set(Task::getStatus, TaskStatus.EXPIRED)
                            .eq(Task::getId, t.getId()));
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

    /**
     * 工作台大屏：任务分项。userId 为 null 表示全员。
     * <ul>
     *   <li>totalTaskCount — 全部状态
     *   <li>activeTaskCount — 在办：待接受、驳回审批中、进行中、待审核、已打回
     *   <li>completedTaskCount — 已完成（累计）
     *   <li>failedTaskCount — 失败：已过期、已取消
     *   <li>incompleteTaskCount — 未完成（总任务 − 已完成）
     * </ul>
     */
    private void fillWorkbenchTaskBreakdown(Map<String, Object> out, Long userId) {
        LambdaQueryWrapper<Task> scope = new LambdaQueryWrapper<>();
        if (userId != null) {
            scope.eq(Task::getUserId, userId);
        }
        long total = taskMapper.selectCount(scope);

        LambdaQueryWrapper<Task> activeQ =
                new LambdaQueryWrapper<Task>()
                        .in(
                                Task::getStatus,
                                TaskStatus.PENDING_ACCEPT,
                                TaskStatus.REJECT_PENDING,
                                TaskStatus.IN_PROGRESS,
                                TaskStatus.PENDING_REVIEW,
                                TaskStatus.SENT_BACK);
        if (userId != null) {
            activeQ.eq(Task::getUserId, userId);
        }
        long active = taskMapper.selectCount(activeQ);

        LambdaQueryWrapper<Task> completedQ =
                new LambdaQueryWrapper<Task>().eq(Task::getStatus, TaskStatus.COMPLETED);
        if (userId != null) {
            completedQ.eq(Task::getUserId, userId);
        }
        long completed = taskMapper.selectCount(completedQ);

        LambdaQueryWrapper<Task> failedQ =
                new LambdaQueryWrapper<Task>()
                        .in(Task::getStatus, TaskStatus.EXPIRED, TaskStatus.CANCELLED);
        if (userId != null) {
            failedQ.eq(Task::getUserId, userId);
        }
        long failed = taskMapper.selectCount(failedQ);

        out.put("totalTaskCount", total);
        out.put("activeTaskCount", active);
        out.put("completedTaskCount", completed);
        out.put("failedTaskCount", failed);
        out.put("incompleteTaskCount", total - completed);
    }

    private record PeriodBounds(LocalDateTime startInclusive, LocalDateTime endExclusive) {
        boolean isAllTime() {
            return startInclusive == null && endExclusive == null;
        }
    }

    private PeriodBounds resolvePeriodBounds(WorkbenchPeriod period, LocalDateTime now) {
        LocalDate d = now.toLocalDate();
        return switch (period) {
            case DAY -> new PeriodBounds(d.atStartOfDay(), d.plusDays(1).atStartOfDay());
            case MONTH -> {
                YearMonth ym = YearMonth.from(d);
                yield new PeriodBounds(
                        ym.atDay(1).atStartOfDay(), ym.plusMonths(1).atDay(1).atStartOfDay());
            }
            case QUARTER -> {
                int m = d.getMonthValue();
                int firstMonthOfQ = ((m - 1) / 3) * 3 + 1;
                LocalDate qs = LocalDate.of(d.getYear(), firstMonthOfQ, 1);
                yield new PeriodBounds(qs.atStartOfDay(), qs.plusMonths(3).atStartOfDay());
            }
            case YEAR -> {
                LocalDate ys = LocalDate.of(d.getYear(), 1, 1);
                yield new PeriodBounds(ys.atStartOfDay(), ys.plusYears(1).atStartOfDay());
            }
            case ALL -> new PeriodBounds(null, null);
        };
    }

    private long countCompletedTasksInPeriod(Long userId, LocalDateTime start, LocalDateTime endExclusive) {
        LambdaQueryWrapper<Task> q = new LambdaQueryWrapper<Task>().eq(Task::getStatus, TaskStatus.COMPLETED);
        if (userId != null) {
            q.eq(Task::getUserId, userId);
        }
        if (start != null) {
            q.ge(Task::getUpdatedAt, start);
        }
        if (endExclusive != null) {
            q.lt(Task::getUpdatedAt, endExclusive);
        }
        return taskMapper.selectCount(q);
    }

    /** 按所选窗口的入账工时（work_logs.created_at）与完成任务数（状态完成且 updated_at 落在窗口内） */
    private void fillWorkbenchPeriodStats(
            Map<String, Object> out, Long userId, WorkbenchPeriod period, LocalDateTime now) {
        PeriodBounds b = resolvePeriodBounds(period, now);
        BigDecimal hours;
        if (b.isAllTime()) {
            if (userId != null) {
                hours = sumActualHoursAllTime(userId);
            } else {
                hours = sumActualHoursAllUsersBetween(null, null);
            }
        } else {
            if (userId != null) {
                hours = sumActualHoursBetween(userId, b.startInclusive(), b.endExclusive());
            } else {
                hours = sumActualHoursAllUsersBetween(b.startInclusive(), b.endExclusive());
            }
        }
        out.put("periodSettledWorkHours", hours.setScale(2, RoundingMode.HALF_UP));
        long pc =
                b.isAllTime()
                        ? countCompletedTasksInPeriod(userId, null, null)
                        : countCompletedTasksInPeriod(userId, b.startInclusive(), b.endExclusive());
        out.put("periodCompletedTaskCount", pc);
        out.put("workbenchPeriod", period.name());
        out.put("periodLabel", period.getLabel());
    }

    /** 员工工作台：任务分项、本月完成数、本月入账工时、近 6 月趋势 */
    public Map<String, Object> employeeWorkbenchStats(Long userId, WorkbenchPeriod period) {
        Map<String, Object> out = new HashMap<>();
        fillWorkbenchTaskBreakdown(out, userId);
        LocalDateTime now = LocalDateTime.now();
        YearMonth ymNow = YearMonth.from(now.toLocalDate());
        LocalDateTime monthStart = ymNow.atDay(1).atStartOfDay();
        LocalDateTime monthEnd = ymNow.plusMonths(1).atDay(1).atStartOfDay();

        long monthCompleted =
                taskMapper.selectCount(
                        new LambdaQueryWrapper<Task>()
                                .eq(Task::getUserId, userId)
                                .eq(Task::getStatus, TaskStatus.COMPLETED)
                                .ge(Task::getUpdatedAt, monthStart)
                                .lt(Task::getUpdatedAt, monthEnd));
        out.put("monthCompletedTaskCount", monthCompleted);

        BigDecimal monthHours = sumActualHoursBetween(userId, monthStart, monthEnd);
        out.put("monthSettledWorkHours", monthHours.setScale(2, RoundingMode.HALF_UP));

        BigDecimal lifeHours = sumActualHoursAllTime(userId);
        out.put("totalWorkHours", lifeHours.setScale(2, RoundingMode.HALF_UP));

        fillWorkbenchPeriodStats(out, userId, period, now);

        List<String> chartMonthLabels = new ArrayList<>();
        List<Double> chartWorkHours = new ArrayList<>();
        List<Long> chartCompletedTasks = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            YearMonth ym = ymNow.minusMonths(i);
            LocalDateTime start = ym.atDay(1).atStartOfDay();
            LocalDateTime end = ym.plusMonths(1).atDay(1).atStartOfDay();
            chartMonthLabels.add(ym.getYear() + "年" + ym.getMonthValue() + "月");
            chartWorkHours.add(
                    sumActualHoursBetween(userId, start, end).setScale(2, RoundingMode.HALF_UP).doubleValue());
            long cc =
                    taskMapper.selectCount(
                            new LambdaQueryWrapper<Task>()
                                    .eq(Task::getUserId, userId)
                                    .eq(Task::getStatus, TaskStatus.COMPLETED)
                                    .ge(Task::getUpdatedAt, start)
                                    .lt(Task::getUpdatedAt, end));
            chartCompletedTasks.add(cc);
        }
        out.put("chartMonthLabels", chartMonthLabels);
        out.put("chartWorkHours", chartWorkHours);
        out.put("chartCompletedTasks", chartCompletedTasks);
        return out;
    }

    /** 管理端：全员任务分项、本月完成/本月工时/累计工时 + 近 6 月趋势 */
    public Map<String, Object> adminGlobalWorkbenchStats(WorkbenchPeriod period) {
        Map<String, Object> out = new HashMap<>();
        fillWorkbenchTaskBreakdown(out, null);
        LocalDateTime now = LocalDateTime.now();
        YearMonth ymNow = YearMonth.from(now.toLocalDate());
        LocalDateTime monthStart = ymNow.atDay(1).atStartOfDay();
        LocalDateTime monthEnd = ymNow.plusMonths(1).atDay(1).atStartOfDay();

        long monthCompleted =
                taskMapper.selectCount(
                        new LambdaQueryWrapper<Task>()
                                .eq(Task::getStatus, TaskStatus.COMPLETED)
                                .ge(Task::getUpdatedAt, monthStart)
                                .lt(Task::getUpdatedAt, monthEnd));
        out.put("monthCompletedTaskCount", monthCompleted);

        BigDecimal monthHours = sumActualHoursAllUsersBetween(monthStart, monthEnd);
        out.put("monthSettledWorkHours", monthHours.setScale(2, RoundingMode.HALF_UP));

        BigDecimal totalHours = sumActualHoursAllUsersBetween(null, null);
        out.put("totalWorkHours", totalHours.setScale(2, RoundingMode.HALF_UP));

        fillWorkbenchPeriodStats(out, null, period, now);

        List<String> chartMonthLabels = new ArrayList<>();
        List<Double> chartWorkHours = new ArrayList<>();
        List<Long> chartCompletedTasks = new ArrayList<>();
        for (int i = 5; i >= 0; i--) {
            YearMonth ym = ymNow.minusMonths(i);
            LocalDateTime start = ym.atDay(1).atStartOfDay();
            LocalDateTime end = ym.plusMonths(1).atDay(1).atStartOfDay();
            chartMonthLabels.add(ym.getYear() + "年" + ym.getMonthValue() + "月");
            chartWorkHours.add(
                    sumActualHoursAllUsersBetween(start, end).setScale(2, RoundingMode.HALF_UP).doubleValue());
            long cc =
                    taskMapper.selectCount(
                            new LambdaQueryWrapper<Task>()
                                    .eq(Task::getStatus, TaskStatus.COMPLETED)
                                    .ge(Task::getUpdatedAt, start)
                                    .lt(Task::getUpdatedAt, end));
            chartCompletedTasks.add(cc);
        }
        out.put("chartMonthLabels", chartMonthLabels);
        out.put("chartWorkHours", chartWorkHours);
        out.put("chartCompletedTasks", chartCompletedTasks);
        return out;
    }

    private BigDecimal sumActualHoursAllTime(Long userId) {
        List<WorkLog> logs =
                workLogMapper.selectList(new LambdaQueryWrapper<WorkLog>().eq(WorkLog::getUserId, userId));
        BigDecimal sum = BigDecimal.ZERO;
        for (WorkLog w : logs) {
            if (w.getActualHours() != null) {
                sum = sum.add(w.getActualHours());
            }
        }
        return sum;
    }

    /** start、end 均为 null 时汇总全表 */
    private BigDecimal sumActualHoursAllUsersBetween(LocalDateTime start, LocalDateTime end) {
        LambdaQueryWrapper<WorkLog> q = new LambdaQueryWrapper<>();
        if (start != null) {
            q.ge(WorkLog::getCreatedAt, start);
        }
        if (end != null) {
            q.lt(WorkLog::getCreatedAt, end);
        }
        List<WorkLog> logs = workLogMapper.selectList(q);
        BigDecimal sum = BigDecimal.ZERO;
        for (WorkLog w : logs) {
            if (w.getActualHours() != null) {
                sum = sum.add(w.getActualHours());
            }
        }
        return sum;
    }

    private BigDecimal sumActualHoursBetween(Long userId, LocalDateTime start, LocalDateTime end) {
        List<WorkLog> logs =
                workLogMapper.selectList(
                        new LambdaQueryWrapper<WorkLog>()
                                .eq(WorkLog::getUserId, userId)
                                .ge(WorkLog::getCreatedAt, start)
                                .lt(WorkLog::getCreatedAt, end));
        BigDecimal sum = BigDecimal.ZERO;
        for (WorkLog w : logs) {
            if (w.getActualHours() != null) {
                sum = sum.add(w.getActualHours());
            }
        }
        return sum;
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
            taskMapper.update(
                    null,
                    new LambdaUpdateWrapper<Task>()
                            .set(Task::getDeadlineRemindSent, true)
                            .eq(Task::getId, t.getId()));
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
