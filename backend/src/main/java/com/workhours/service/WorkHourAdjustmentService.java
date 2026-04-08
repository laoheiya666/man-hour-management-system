package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.BusinessException;
import com.workhours.constant.Roles;
import com.workhours.constant.TaskStatus;
import com.workhours.entity.Task;
import com.workhours.entity.User;
import com.workhours.entity.WorkHourAdjustment;
import com.workhours.entity.WorkLog;
import com.workhours.mapper.TaskMapper;
import com.workhours.mapper.UserMapper;
import com.workhours.mapper.WorkHourAdjustmentMapper;
import com.workhours.mapper.WorkLogMapper;
import com.workhours.util.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class WorkHourAdjustmentService {

    private final WorkHourAdjustmentMapper adjustmentMapper;
    private final TaskMapper taskMapper;
    private final WorkLogMapper workLogMapper;
    private final UserMapper userMapper;
    private final NotificationService notificationService;

    /**
     * 当前员工视角下「若不接受调整则仍按此执行」的工时基线：
     * pendingLogHours &gt; 最新 WorkLog 实际工时 &gt; stdWorkHourSnapshot &gt; 0.1。
     */
    private BigDecimal resolveBaselineHours(Task task) {
        if (task.getPendingLogHours() != null) {
            return task.getPendingLogHours();
        }
        WorkLog wl =
                workLogMapper.selectOne(
                        new LambdaQueryWrapper<WorkLog>()
                                .eq(WorkLog::getTaskId, task.getId())
                                .orderByDesc(WorkLog::getId)
                                .last("LIMIT 1"));
        if (wl != null && wl.getActualHours() != null) {
            return wl.getActualHours();
        }
        if (task.getStdWorkHourSnapshot() != null) {
            return task.getStdWorkHourSnapshot();
        }
        return new BigDecimal("0.1");
    }

    @Transactional
    public WorkHourAdjustment createRequest(Long taskId, BigDecimal newHours, String reason) {
        User admin = userMapper.selectById(CurrentUser.id());
        if (admin == null || !Roles.ADMIN.equals(admin.getRole())) {
            throw new BusinessException("需要管理员");
        }
        if (newHours == null) {
            throw new BusinessException("请填写新工时");
        }
        Task task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new BusinessException("任务不存在");
        }
        if (TaskStatus.CANCELLED.equals(task.getStatus()) || TaskStatus.EXPIRED.equals(task.getStatus())) {
            throw new BusinessException("任务已结束，不可发起工时调整");
        }
        long pendingAdmin =
                adjustmentMapper.selectCount(
                        new LambdaQueryWrapper<WorkHourAdjustment>()
                                .eq(WorkHourAdjustment::getTaskId, taskId)
                                .eq(WorkHourAdjustment::getStatus, "PENDING")
                                .eq(WorkHourAdjustment::getInitiator, "ADMIN"));
        if (pendingAdmin > 0) {
            throw new BusinessException("该任务已有待员工确认的工时调整，请待员工处理后再发起");
        }
        BigDecimal oldHours = resolveBaselineHours(task);

        WorkHourAdjustment a = new WorkHourAdjustment();
        a.setTaskId(taskId);
        a.setUserId(task.getUserId());
        a.setOldHours(oldHours);
        a.setNewHours(newHours);
        a.setReason(reason != null ? reason : "");
        a.setStatus("PENDING");
        a.setInitiator("ADMIN");
        a.setAdminApproverId(null);
        a.setCreatedBy(admin.getId());
        a.setCreatedAt(LocalDateTime.now());
        adjustmentMapper.insert(a);
        String reasonShort = reason != null && !reason.isBlank() ? (" 说明：" + reason) : "";
        notificationService.notifyUser(
                task.getUserId(),
                "工时修改待确认",
                "管理员提议将该任务入账工时由 "
                        + oldHours.stripTrailingZeros().toPlainString()
                        + " 小时调整为 "
                        + newHours.stripTrailingZeros().toPlainString()
                        + " 小时。"
                        + reasonShort
                        + " 请于填报页或任务相关入口确认或拒绝；拒绝则任务仍在进行中，仍按原约定执行。",
                "WH_ADJUST",
                a.getId());
        return a;
    }

    @Transactional
    public WorkHourAdjustment createEmployeeRequest(Long taskId, BigDecimal newHours, String reason) {
        Long uid = CurrentUser.id();
        if (taskId == null || newHours == null) {
            throw new BusinessException("请填写任务与新工时");
        }
        Task task = taskMapper.selectById(taskId);
        if (task == null) {
            throw new BusinessException("任务不存在");
        }
        if (!Objects.equals(task.getUserId(), uid)) {
            throw new BusinessException("只能为自己的任务申请修改工时");
        }
        if (!TaskStatus.COMPLETED.equals(task.getStatus())) {
            throw new BusinessException("仅已完成的任务可申请修改工时");
        }
        WorkLog wl = workLogMapper.selectOne(
                new LambdaQueryWrapper<WorkLog>()
                        .eq(WorkLog::getTaskId, taskId)
                        .orderByDesc(WorkLog::getId)
                        .last("LIMIT 1"));
        if (wl == null) {
            throw new BusinessException("无工时记录，无法申请调整");
        }
        long pending = adjustmentMapper.selectCount(
                new LambdaQueryWrapper<WorkHourAdjustment>()
                        .eq(WorkHourAdjustment::getTaskId, taskId)
                        .eq(WorkHourAdjustment::getInitiator, "EMPLOYEE")
                        .eq(WorkHourAdjustment::getStatus, "PENDING_ADMIN"));
        if (pending > 0) {
            throw new BusinessException("该任务已有待审批的工时修改申请");
        }
        WorkHourAdjustment a = new WorkHourAdjustment();
        a.setTaskId(taskId);
        a.setUserId(task.getUserId());
        a.setOldHours(wl.getActualHours());
        a.setNewHours(newHours);
        a.setReason(reason != null ? reason : "");
        a.setStatus("PENDING_ADMIN");
        a.setInitiator("EMPLOYEE");
        a.setAdminApproverId(null);
        a.setCreatedBy(uid);
        a.setCreatedAt(LocalDateTime.now());
        adjustmentMapper.insert(a);
        notificationService.notifyAllAdmins(
                "员工申请修改工时",
                "任务 " + taskId + "，待您审批（调整单 #" + a.getId() + "）",
                "WH_ADJUST_REQUEST",
                a.getId());
        return a;
    }

    @Transactional
    public WorkHourAdjustment adminReviewEmployeeRequest(Long id, boolean approve, String declineReason) {
        User admin = userMapper.selectById(CurrentUser.id());
        if (admin == null || !Roles.ADMIN.equals(admin.getRole())) {
            throw new BusinessException("需要管理员");
        }
        WorkHourAdjustment a = adjustmentMapper.selectById(id);
        if (a == null) {
            throw new BusinessException("记录不存在");
        }
        if (!"EMPLOYEE".equals(a.getInitiator()) || !"PENDING_ADMIN".equals(a.getStatus())) {
            throw new BusinessException("当前记录不可审批");
        }
        if (approve) {
            a.setStatus("PENDING");
            a.setAdminApproverId(admin.getId());
            adjustmentMapper.updateById(a);
            notificationService.notifyUser(
                    a.getUserId(),
                    "工时修改待确认",
                    "管理员已同意您的申请，请确认是否按新工时调整",
                    "WH_ADJUST",
                    a.getId());
        } else {
            a.setStatus("ADMIN_DECLINED");
            adjustmentMapper.updateById(a);
            notificationService.notifyUser(
                    a.getUserId(),
                    "工时修改申请未通过",
                    declineReason != null && !declineReason.isBlank() ? declineReason : "管理员未通过您的工时修改申请",
                    "WH_ADJUST_DENIED",
                    a.getId());
        }
        return a;
    }

    public Page<WorkHourAdjustment> pageForUser(Long userId, int page, int size) {
        return adjustmentMapper.selectPage(
                new Page<>(page, size),
                new LambdaQueryWrapper<WorkHourAdjustment>()
                        .eq(WorkHourAdjustment::getUserId, userId)
                        .eq(WorkHourAdjustment::getStatus, "PENDING")
                        .orderByDesc(WorkHourAdjustment::getId));
    }

    @Transactional
    public WorkHourAdjustment respond(Long id, boolean confirm) {
        WorkHourAdjustment a = adjustmentMapper.selectById(id);
        if (a == null || !a.getUserId().equals(CurrentUser.id())) {
            throw new BusinessException("记录不存在");
        }
        if (!"PENDING".equals(a.getStatus())) {
            throw new BusinessException("已处理");
        }
        Task task = taskMapper.selectById(a.getTaskId());
        if (task == null) {
            throw new BusinessException("任务不存在");
        }
        a.setRespondedAt(LocalDateTime.now());
        if (confirm) {
            a.setStatus("CONFIRMED");
            /* 已完成的任务：直接改最新一条工时记录；进行中/待审核等：写入 pending_log_hours，等审核通过时入账 */
            if (TaskStatus.COMPLETED.equals(task.getStatus())) {
                WorkLog wl =
                        workLogMapper.selectOne(
                                new LambdaQueryWrapper<WorkLog>()
                                        .eq(WorkLog::getTaskId, a.getTaskId())
                                        .orderByDesc(WorkLog::getId)
                                        .last("LIMIT 1"));
                if (wl != null) {
                    wl.setActualHours(a.getNewHours());
                    workLogMapper.updateById(wl);
                }
            } else {
                task.setPendingLogHours(a.getNewHours());
                taskMapper.updateById(task);
            }
        } else {
            a.setStatus("REJECTED");
        }
        adjustmentMapper.updateById(a);
        if (confirm) {
            Long notifyTo = a.getAdminApproverId() != null ? a.getAdminApproverId() : a.getCreatedBy();
            notificationService.notifyUser(
                    notifyTo,
                    "工时调整已处理",
                    "员工已同意按新工时执行；未完成任务将在审核通过时按约定入账。",
                    "WH_ADJUST_DONE",
                    a.getId());
        } else {
            String content =
                    "任务「"
                            + task.getTitle()
                            + "」：员工不同意将工时自 "
                            + a.getOldHours().stripTrailingZeros().toPlainString()
                            + " 调整为 "
                            + a.getNewHours().stripTrailingZeros().toPlainString()
                            + "，任务仍在进行中，仍按原工时约定与要求执行。";
            notificationService.notifyAllAdmins("员工未同意工时调整", content, "WH_ADJUST_DONE", a.getId());
        }
        return a;
    }

    public Page<WorkHourAdjustment> pageMyEmployeeRequests(Long userId, int page, int size) {
        return adjustmentMapper.selectPage(
                new Page<>(page, size),
                new LambdaQueryWrapper<WorkHourAdjustment>()
                        .eq(WorkHourAdjustment::getCreatedBy, userId)
                        .eq(WorkHourAdjustment::getInitiator, "EMPLOYEE")
                        .orderByDesc(WorkHourAdjustment::getId));
    }

    public Page<WorkHourAdjustment> pageAdmin(
            int page,
            int size,
            String status,
            Long taskId,
            Long userId,
            String keyword
    ) {
        LambdaQueryWrapper<WorkHourAdjustment> q = new LambdaQueryWrapper<>();
        if (status != null && !status.isBlank()) {
            q.eq(WorkHourAdjustment::getStatus, status);
        }
        if (taskId != null) {
            q.eq(WorkHourAdjustment::getTaskId, taskId);
        }
        if (userId != null) {
            q.eq(WorkHourAdjustment::getUserId, userId);
        }
        if (keyword != null && !keyword.isBlank()) {
            q.like(WorkHourAdjustment::getReason, keyword);
        }
        q.orderByDesc(WorkHourAdjustment::getId);
        return adjustmentMapper.selectPage(new Page<>(page, size), q);
    }
}
