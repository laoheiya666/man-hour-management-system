package com.workhours.service;



import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import com.workhours.constant.Roles;

import com.workhours.entity.Project;

import com.workhours.entity.Task;

import com.workhours.entity.User;

import com.workhours.entity.WorkLog;

import com.workhours.mapper.ProjectMapper;

import com.workhours.mapper.TaskMapper;

import com.workhours.mapper.UserMapper;

import com.workhours.mapper.WorkLogMapper;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;



import java.math.BigDecimal;

import java.time.LocalDateTime;

import java.util.ArrayList;

import java.util.HashSet;

import java.util.List;

import java.util.Map;

import java.util.Objects;

import java.util.Set;

import java.util.stream.Collectors;



@Service

@RequiredArgsConstructor

public class WorkHourQueryService {



    private final WorkLogMapper workLogMapper;

    private final TaskMapper taskMapper;

    private final UserMapper userMapper;

    private final ProjectMapper projectMapper;

    private final TaskService taskService;



    public Page<Map<String, Object>> pageEnriched(

            int page,

            int size,

            Long filterUserId,

            Long taskId,

            String keyword,

            String taskTitle,

            String projectTitle,

            LocalDateTime projectCreatedFrom,

            LocalDateTime projectCreatedTo,

            LocalDateTime taskAssignedFrom,

            LocalDateTime taskAssignedTo,

            String assigneeKeyword,

            Integer reworkRound,

            BigDecimal hoursMin,

            BigDecimal hoursMax,

            String remark,

            LocalDateTime createdFrom,

            LocalDateTime createdTo,

            Long currentUserId,

            boolean admin

    ) {

        LambdaQueryWrapper<WorkLog> q = buildQuery(

                filterUserId,

                taskId,

                keyword,

                taskTitle,

                projectTitle,

                projectCreatedFrom,

                projectCreatedTo,

                taskAssignedFrom,

                taskAssignedTo,

                assigneeKeyword,

                reworkRound,

                hoursMin,

                hoursMax,

                remark,

                createdFrom,

                createdTo,

                currentUserId,

                admin

        );

        q.orderByDesc(WorkLog::getId);

        Page<WorkLog> p = workLogMapper.selectPage(new Page<>(page, size), q);

        List<WorkLog> rec = p.getRecords();



        Page<Map<String, Object>> out = new Page<>(p.getCurrent(), p.getSize(), p.getTotal());

        out.setRecords(enrichRecords(rec));

        return out;

    }

    /**
     * 与 {@link #pageEnriched} 相同筛选条件下的：本段入账工时（actual_hours）求和、返工次数列求和（与表格逐行展示的任务返工轮次相加一致，同一任务多行会重复计入）。
     */
    public Map<String, Object> aggregateFiltered(
            Long filterUserId,
            Long taskId,
            String keyword,
            String taskTitle,
            String projectTitle,
            LocalDateTime projectCreatedFrom,
            LocalDateTime projectCreatedTo,
            LocalDateTime taskAssignedFrom,
            LocalDateTime taskAssignedTo,
            String assigneeKeyword,
            Integer reworkRound,
            BigDecimal hoursMin,
            BigDecimal hoursMax,
            String remark,
            LocalDateTime createdFrom,
            LocalDateTime createdTo,
            Long currentUserId,
            boolean admin) {
        LambdaQueryWrapper<WorkLog> q = buildQuery(
                filterUserId,
                taskId,
                keyword,
                taskTitle,
                projectTitle,
                projectCreatedFrom,
                projectCreatedTo,
                taskAssignedFrom,
                taskAssignedTo,
                assigneeKeyword,
                reworkRound,
                hoursMin,
                hoursMax,
                remark,
                createdFrom,
                createdTo,
                currentUserId,
                admin);
        q.select(WorkLog::getTaskId, WorkLog::getActualHours);
        List<WorkLog> logs = workLogMapper.selectList(q);
        BigDecimal sumHours = BigDecimal.ZERO;
        for (WorkLog wl : logs) {
            if (wl.getActualHours() != null) {
                sumHours = sumHours.add(wl.getActualHours());
            }
        }
        Set<Long> tids = logs.stream()
                .map(WorkLog::getTaskId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Integer> reworkByTask = new java.util.HashMap<>();
        if (!tids.isEmpty()) {
            List<Task> tasks = taskMapper.selectList(new LambdaQueryWrapper<Task>().in(Task::getId, tids));
            for (Task t : tasks) {
                reworkByTask.put(t.getId(), t.getReworkRound() != null ? t.getReworkRound() : 0);
            }
        }
        long sumRework = 0;
        for (WorkLog wl : logs) {
            if (wl.getTaskId() != null) {
                sumRework += reworkByTask.getOrDefault(wl.getTaskId(), 0);
            }
        }
        Map<String, Object> out = new java.util.HashMap<>();
        out.put("filteredSumHours", sumHours);
        out.put("filteredSumRework", sumRework);
        return out;
    }

    public List<Map<String, Object>> listAllEnrichedForExport(

            Long filterUserId,

            Long taskId,

            String keyword,

            String taskTitle,

            String projectTitle,

            LocalDateTime projectCreatedFrom,

            LocalDateTime projectCreatedTo,

            LocalDateTime taskAssignedFrom,

            LocalDateTime taskAssignedTo,

            String assigneeKeyword,

            Integer reworkRound,

            BigDecimal hoursMin,

            BigDecimal hoursMax,

            String remark,

            LocalDateTime createdFrom,

            LocalDateTime createdTo,

            Long currentUserId,

            boolean admin

    ) {

        LambdaQueryWrapper<WorkLog> q = buildQuery(

                filterUserId,

                taskId,

                keyword,

                taskTitle,

                projectTitle,

                projectCreatedFrom,

                projectCreatedTo,

                taskAssignedFrom,

                taskAssignedTo,

                assigneeKeyword,

                reworkRound,

                hoursMin,

                hoursMax,

                remark,

                createdFrom,

                createdTo,

                currentUserId,

                admin

        );

        q.orderByDesc(WorkLog::getId);

        List<WorkLog> rec = workLogMapper.selectList(q);

        return enrichRecords(rec);

    }



    public Map<String, Object> enrichOne(WorkLog wl) {

        if (wl == null) {

            return Map.of();

        }

        List<Map<String, Object>> l = enrichRecords(List.of(wl));

        return l.isEmpty() ? Map.of() : l.get(0);

    }



    private boolean hasStructuredTaskFilters(

            String taskTitle,

            String projectTitle,

            LocalDateTime projectCreatedFrom,

            LocalDateTime projectCreatedTo,

            LocalDateTime taskAssignedFrom,

            LocalDateTime taskAssignedTo,

            Integer reworkRound

    ) {

        if (taskTitle != null && !taskTitle.isBlank()) {

            return true;

        }

        if (projectTitle != null && !projectTitle.isBlank()) {

            return true;

        }

        if (projectCreatedFrom != null || projectCreatedTo != null) {

            return true;

        }

        if (taskAssignedFrom != null || taskAssignedTo != null) {

            return true;

        }

        return reworkRound != null;

    }



    private LambdaQueryWrapper<WorkLog> buildQuery(

            Long filterUserId,

            Long taskId,

            String keyword,

            String taskTitle,

            String projectTitle,

            LocalDateTime projectCreatedFrom,

            LocalDateTime projectCreatedTo,

            LocalDateTime taskAssignedFrom,

            LocalDateTime taskAssignedTo,

            String assigneeKeyword,

            Integer reworkRound,

            BigDecimal hoursMin,

            BigDecimal hoursMax,

            String remark,

            LocalDateTime createdFrom,

            LocalDateTime createdTo,

            Long currentUserId,

            boolean admin

    ) {

        LambdaQueryWrapper<WorkLog> q = new LambdaQueryWrapper<>();

        if (!admin) {

            q.eq(WorkLog::getUserId, currentUserId);

        } else if (filterUserId != null) {

            q.eq(WorkLog::getUserId, filterUserId);

        }



        if (assigneeKeyword != null && !assigneeKeyword.isBlank()) {

            String kw = assigneeKeyword.trim();
            List<User> us =
                    userMapper.selectList(
                            new LambdaQueryWrapper<User>()
                                    .and(
                                            w ->
                                                    w.like(User::getUsername, kw)
                                                            .or()
                                                            .like(User::getDisplayName, kw)));

            Set<Long> uids = us.stream().map(User::getId).collect(Collectors.toSet());

            if (uids.isEmpty()) {

                return q.eq(WorkLog::getId, -1L);

            }

            q.in(WorkLog::getUserId, uids);

        }



        if (hoursMin != null) {

            q.ge(WorkLog::getActualHours, hoursMin);

        }

        if (hoursMax != null) {

            q.le(WorkLog::getActualHours, hoursMax);

        }



        if (remark != null && !remark.isBlank()) {

            q.like(WorkLog::getRemark, remark.trim());

        }



        if (createdFrom != null) {

            q.ge(WorkLog::getCreatedAt, createdFrom);

        }

        if (createdTo != null) {

            q.le(WorkLog::getCreatedAt, createdTo);

        }



        Set<Long> constrainedTaskIds = null;

        if (taskId != null) {

            constrainedTaskIds = new HashSet<>();

            constrainedTaskIds.add(taskId);

        }



        if (taskTitle != null && !taskTitle.isBlank()) {

            String tt = taskTitle.trim();

            List<Task> byTitle = taskMapper.selectList(

                    new LambdaQueryWrapper<Task>().like(Task::getTitle, tt)

            );

            Set<Long> ids = byTitle.stream().map(Task::getId).collect(Collectors.toCollection(HashSet::new));

            addTasksMatchingNumericId(tt, ids);

            constrainedTaskIds = intersectTaskIds(constrainedTaskIds, ids);

        }



        if (projectTitle != null && !projectTitle.isBlank()) {

            List<Project> byProjTitle = projectMapper.selectList(

                    new LambdaQueryWrapper<Project>().like(Project::getTitle, projectTitle.trim())

            );

            if (byProjTitle.isEmpty()) {

                return q.eq(WorkLog::getId, -1L);

            }

            Set<Long> pids = byProjTitle.stream().map(Project::getId).collect(Collectors.toSet());

            List<Task> byProj = taskMapper.selectList(new LambdaQueryWrapper<Task>().in(Task::getProjectId, pids));

            Set<Long> ids = byProj.stream().map(Task::getId).collect(Collectors.toCollection(HashSet::new));

            constrainedTaskIds = intersectTaskIds(constrainedTaskIds, ids);

        }



        if (projectCreatedFrom != null || projectCreatedTo != null) {

            LambdaQueryWrapper<Project> pq = new LambdaQueryWrapper<>();

            if (projectCreatedFrom != null) {

                pq.ge(Project::getCreatedAt, projectCreatedFrom);

            }

            if (projectCreatedTo != null) {

                pq.le(Project::getCreatedAt, projectCreatedTo);

            }

            List<Project> ps = projectMapper.selectList(pq);

            if (ps.isEmpty()) {

                return q.eq(WorkLog::getId, -1L);

            }

            Set<Long> pids = ps.stream().map(Project::getId).collect(Collectors.toSet());

            List<Task> byProj = taskMapper.selectList(new LambdaQueryWrapper<Task>().in(Task::getProjectId, pids));

            Set<Long> ids = byProj.stream().map(Task::getId).collect(Collectors.toCollection(HashSet::new));

            constrainedTaskIds = intersectTaskIds(constrainedTaskIds, ids);

        }



        if (taskAssignedFrom != null || taskAssignedTo != null) {

            LambdaQueryWrapper<Task> tq = new LambdaQueryWrapper<>();

            if (taskAssignedFrom != null) {

                tq.ge(Task::getAssignedAt, taskAssignedFrom);

            }

            if (taskAssignedTo != null) {

                tq.le(Task::getAssignedAt, taskAssignedTo);

            }

            List<Task> ts = taskMapper.selectList(tq);

            Set<Long> ids = ts.stream().map(Task::getId).collect(Collectors.toCollection(HashSet::new));

            constrainedTaskIds = intersectTaskIds(constrainedTaskIds, ids);

        }



        if (reworkRound != null) {

            List<Task> ts = taskMapper.selectList(

                    new LambdaQueryWrapper<Task>().eq(Task::getReworkRound, reworkRound)

            );

            Set<Long> ids = ts.stream().map(Task::getId).collect(Collectors.toCollection(HashSet::new));

            constrainedTaskIds = intersectTaskIds(constrainedTaskIds, ids);

        }



        if (constrainedTaskIds != null) {

            if (constrainedTaskIds.isEmpty()) {

                return q.eq(WorkLog::getId, -1L);

            }

            q.in(WorkLog::getTaskId, constrainedTaskIds);

        }



        boolean structured = hasStructuredTaskFilters(

                taskTitle,

                projectTitle,

                projectCreatedFrom,

                projectCreatedTo,

                taskAssignedFrom,

                taskAssignedTo,

                reworkRound

        );

        if (keyword != null && !keyword.isBlank()) {

            if (!structured && (remark == null || remark.isBlank())) {

                applyKeyword(q, keyword.trim());

            }

        }



        return q;

    }



    private static Set<Long> intersectTaskIds(Set<Long> current, Set<Long> next) {

        if (next == null || next.isEmpty()) {

            return new HashSet<>();

        }

        if (current == null) {

            return new HashSet<>(next);

        }

        current.retainAll(next);

        return current;

    }



    private void applyKeyword(LambdaQueryWrapper<WorkLog> q, String kw) {

        Set<Long> taskIds = new HashSet<>();

        addTasksMatchingNumericId(kw, taskIds);

        List<Task> byTitle = taskMapper.selectList(new LambdaQueryWrapper<Task>().like(Task::getTitle, kw));

        for (Task t : byTitle) {

            taskIds.add(t.getId());

        }

        List<Project> byProjTitle = projectMapper.selectList(new LambdaQueryWrapper<Project>().like(Project::getTitle, kw));

        if (!byProjTitle.isEmpty()) {

            Set<Long> pids = byProjTitle.stream().map(Project::getId).collect(Collectors.toSet());

            List<Task> byProj = taskMapper.selectList(new LambdaQueryWrapper<Task>().in(Task::getProjectId, pids));

            for (Task t : byProj) {

                taskIds.add(t.getId());

            }

        }

        if (taskIds.isEmpty()) {

            q.like(WorkLog::getRemark, kw);

        } else {

            q.and(w -> w.like(WorkLog::getRemark, kw).or().in(WorkLog::getTaskId, taskIds));

        }

    }



    /** 纯数字串时按任务主键精确匹配，便于「任务ID」检索。 */
    private void addTasksMatchingNumericId(String s, Set<Long> into) {
        if (s == null || !s.matches("^\\d{1,18}$")) {
            return;
        }
        try {
            long id = Long.parseLong(s.trim());
            if (id <= 0) {
                return;
            }
            Task t = taskMapper.selectById(id);
            if (t != null) {
                into.add(t.getId());
            }
        } catch (NumberFormatException ignored) {
            // ignore
        }
    }



    private List<Map<String, Object>> enrichRecords(List<WorkLog> rec) {

        if (rec.isEmpty()) {

            return List.of();

        }

        Set<Long> taskIds = rec.stream().map(WorkLog::getTaskId).collect(Collectors.toSet());

        Set<Long> userIds = rec.stream().map(WorkLog::getUserId).collect(Collectors.toSet());

        Map<Long, Task> taskMap = taskIds.isEmpty() ? Map.of() :

                taskMapper.selectList(new LambdaQueryWrapper<Task>().in(Task::getId, taskIds))

                        .stream().collect(Collectors.toMap(Task::getId, t -> t, (a, b) -> a));

        Set<Long> projectIds = taskMap.values().stream().map(Task::getProjectId).collect(Collectors.toSet());

        Map<Long, Project> projectMap = projectIds.isEmpty() ? Map.of() :

                projectMapper.selectList(new LambdaQueryWrapper<Project>().in(Project::getId, projectIds))

                        .stream().collect(Collectors.toMap(Project::getId, p -> p, (a, b) -> a));

        Map<Long, BigDecimal> settlementByProject =
                taskService.batchComputeLastCompletedWorkHours(
                        projectMap.isEmpty() ? Set.of() : projectMap.keySet());

        Map<Long, User> userMap = userIds.isEmpty() ? Map.of() :

                userMapper.selectList(new LambdaQueryWrapper<User>().in(User::getId, userIds))

                        .stream().collect(Collectors.toMap(User::getId, u -> u, (a, b) -> a));



        List<Map<String, Object>> rows = new ArrayList<>();

        for (WorkLog wl : rec) {

            rows.add(toVo(wl, taskMap, projectMap, userMap, settlementByProject));

        }

        return rows;

    }



    private Map<String, Object> toVo(
            WorkLog wl,
            Map<Long, Task> taskMap,
            Map<Long, Project> projectMap,
            Map<Long, User> userMap,
            Map<Long, BigDecimal> settlementByProject) {

        Map<String, Object> m = new java.util.HashMap<>();

        m.put("id", wl.getId());

        m.put("taskId", wl.getTaskId());

        m.put("userId", wl.getUserId());

        m.put("hours", wl.getActualHours());

        m.put("initialWorkHours", wl.getActualHours());

        m.put("workDate", wl.getCreatedAt());

        m.put("remark", wl.getRemark());

        m.put("isRework", wl.getIsRework());



        User u = userMap.get(wl.getUserId());

        String uname = u != null ? u.effectiveDisplayName() : null;

        m.put("username", uname);

        m.put("userName", uname);

        if (uname != null && wl.getUserId() != null) {

            m.put("assigneeLabel", uname + "#" + wl.getUserId());

        } else {

            m.put("assigneeLabel", "—");

        }



        Task t = taskMap.get(wl.getTaskId());

        m.put("taskTitle", t != null ? t.getTitle() : null);
        m.put("taskStatus", t != null ? t.getStatus() : null);

        m.put("reworkRound", t != null ? t.getReworkRound() : null);

        m.put("taskAssignedAt", t != null ? t.getAssignedAt() : null);

        if (t != null) {

            Project p = projectMap.get(t.getProjectId());

            m.put("projectId", t.getProjectId());

            m.put("projectTitle", p != null ? p.getTitle() : null);

            m.put("projectCreatedAt", p != null ? p.getCreatedAt() : null);
            BigDecimal settlement =
                    p != null ? settlementByProject.get(p.getId()) : null;
            m.put("projectSettlementWorkHours", settlement);
            m.put("projectLastCompletedWorkHours", settlement);
            BigDecimal assignStd = t.getStdWorkHourSnapshot();
            if (assignStd == null && p != null) {
                assignStd = p.getStdWorkHour();
            }
            m.put("stdWorkHourAssign", assignStd);
            m.put("negotiationBaselineHours", taskService.resolveNegotiationBaselineHours(t));

        } else {

            m.put("projectId", null);

            m.put("projectTitle", null);

            m.put("projectCreatedAt", null);

            m.put("projectSettlementWorkHours", null);

            m.put("projectLastCompletedWorkHours", null);
            m.put("stdWorkHourAssign", null);
            m.put("negotiationBaselineHours", null);

        }

        return m;

    }



    public boolean isAdmin(Long userId) {

        User me = userMapper.selectById(userId);

        return me != null && Objects.equals(Roles.ADMIN, me.getRole());

    }

}

