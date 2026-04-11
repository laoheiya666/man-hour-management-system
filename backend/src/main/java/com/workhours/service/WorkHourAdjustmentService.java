package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.BusinessException;
import com.workhours.constant.Roles;
import com.workhours.constant.TaskStatus;
import com.workhours.entity.Task;
import com.workhours.entity.User;
import com.workhours.entity.WorkHourAdjustment;
import com.workhours.mapper.TaskMapper;
import com.workhours.mapper.UserMapper;
import com.workhours.mapper.WorkHourAdjustmentMapper;
import com.workhours.util.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class WorkHourAdjustmentService {

    private final WorkHourAdjustmentMapper adjustmentMapper;
    private final TaskMapper taskMapper;
    private final UserMapper userMapper;
    private final NotificationService notificationService;
    private final TaskService taskService;

    /**
     * 当前员工视角下「若不接受调整则仍按此执行」的工时基线，与 {@link TaskService#resolveNegotiationBaselineHours} 一致。
     */
    private BigDecimal resolveBaselineHours(Task task) {
        return taskService.resolveNegotiationBaselineHours(task);
    }

    private void assertTaskAllowsAdjustmentNegotiation(Task task) {
        String s = task.getStatus();
        if (TaskStatus.CANCELLED.equals(s) || TaskStatus.EXPIRED.equals(s)) {
            throw new BusinessException("任务已取消或已过期，不可发起工时协商");
        }
    }

    private boolean hasOpenNegotiation(Long taskId) {
        return adjustmentMapper.selectCount(
                        new LambdaQueryWrapper<WorkHourAdjustment>()
                                .eq(WorkHourAdjustment::getTaskId, taskId)
                                .in(WorkHourAdjustment::getStatus, List.of("PENDING", "PENDING_ADMIN")))
                > 0;
    }

    private static String normalizeAttachmentsJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String t = raw.trim();
        if (t.length() > 20000) {
            throw new BusinessException("附件列表过长");
        }
        return t;
    }

    private void assertReasonPresent(String reason, String reasonHtml) {
        boolean r = reason != null && !reason.isBlank();
        boolean h = reasonHtml != null && !reasonHtml.isBlank() && !isQuillEmpty(reasonHtml);
        if (!r && !h) {
            throw new BusinessException("请填写申请说明（文字或富文本至少一种）");
        }
    }

    private static boolean isQuillEmpty(String html) {
        if (html == null) {
            return true;
        }
        String t = html.replaceAll("<[^>]+>", "").replace("&nbsp;", " ").trim();
        return t.isEmpty();
    }

    private static String stripTagsRoughly(String html) {
        if (html == null) {
            return "";
        }
        return html.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
    }

    /**
     * 将已同意的协商单落实到任务/工时记录（与员工点击「同意」时一致）。
     *
     * @return 若任务原已完成并被重新打开则为 true
     */
    private boolean applyConfirmedAdjustment(WorkHourAdjustment a, Task task) {
        boolean wasCompleted = TaskStatus.COMPLETED.equals(task.getStatus());
        boolean fromPendingReview = TaskStatus.PENDING_REVIEW.equals(task.getStatus());
        Integer reworkSnap = task.getReworkRound();
        String reopenHint;
        String noteHtml;

        if (wasCompleted) {
            reopenHint =
                    "<p>任务原已完成，已重新打开为<strong>进行中</strong>。新约定工时将<strong>在本次任务再次审核通过后</strong>写入工时记录。</p>";
            noteHtml =
                    "<p><strong>工时协商已生效</strong>：约定工时由 "
                            + a.getOldHours().stripTrailingZeros().toPlainString()
                            + " 小时调整为 <strong>"
                            + a.getNewHours().stripTrailingZeros().toPlainString()
                            + "</strong> 小时。</p>"
                            + reopenHint;

            task.setPendingLogHours(a.getNewHours());
            task.setNegotiationReopenBookPending(true);
            task.setStatus(TaskStatus.IN_PROGRESS);
            taskMapper.updateById(task);
            taskService.appendNegotiationSettledTimeline(task.getId(), noteHtml, reworkSnap);
            return true;
        }

        if (fromPendingReview) {
            reopenHint =
                    "<p>任务原处于<strong>待审核</strong>，协商生效后已回到<strong>进行中</strong>；新约定工时在您<strong>再次提交审核并通过后</strong>入账，请更新交付说明后重新提交。</p>";
            taskService.stripPendingReviewAfterNegotiation(task.getId());
            task = taskMapper.selectById(task.getId());
            if (task == null) {
                throw new BusinessException("任务不存在");
            }
        } else {
            reopenHint =
                    "<p>新约定工时将<strong>在本次任务审核通过时</strong>写入工时记录（此前不改已有工时明细）。</p>";
        }

        noteHtml =
                "<p><strong>工时协商已生效</strong>：约定工时由 "
                        + a.getOldHours().stripTrailingZeros().toPlainString()
                        + " 小时调整为 <strong>"
                        + a.getNewHours().stripTrailingZeros().toPlainString()
                        + "</strong> 小时。</p>"
                        + reopenHint;

        task.setNegotiationReopenBookPending(false);
        task.setPendingLogHours(a.getNewHours());
        taskMapper.updateById(task);
        taskService.appendNegotiationSettledTimeline(task.getId(), noteHtml, reworkSnap);
        return false;
    }

    private static String notifySummaryTail(String reason, String reasonHtml, boolean hasAttachments) {
        StringBuilder sb = new StringBuilder();
        if (reason != null && !reason.isBlank()) {
            String s = reason.length() > 180 ? reason.substring(0, 180) + "…" : reason;
            sb.append(" 说明摘抄：").append(s);
        } else if (reasonHtml != null && !reasonHtml.isBlank()) {
            String plain = stripTagsRoughly(reasonHtml);
            if (!plain.isEmpty()) {
                String s = plain.length() > 180 ? plain.substring(0, 180) + "…" : plain;
                sb.append(" 说明摘抄：").append(s);
            }
        }
        if (hasAttachments) {
            sb.append(" （含附件，请在「工时协商中心」查看）");
        }
        return sb.toString();
    }

    @Transactional
    public WorkHourAdjustment createRequest(
            Long taskId,
            BigDecimal newHours,
            String reason,
            String reasonHtml,
            String attachmentsJson
    ) {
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
        assertTaskAllowsAdjustmentNegotiation(task);
        if (hasOpenNegotiation(taskId)) {
            throw new BusinessException("该任务已有进行中的工时协商单，请待处理完毕后再发起");
        }
        assertReasonPresent(reason, reasonHtml);

        BigDecimal oldHours = resolveBaselineHours(task);
        String att = normalizeAttachmentsJson(attachmentsJson);
        boolean hasAtt = att != null;

        WorkHourAdjustment a = new WorkHourAdjustment();
        a.setTaskId(taskId);
        a.setUserId(task.getUserId());
        a.setOldHours(oldHours);
        a.setNewHours(newHours);
        a.setReason(reason != null ? reason : "");
        a.setReasonHtml(reasonHtml != null && !reasonHtml.isBlank() ? reasonHtml : null);
        a.setAttachmentsJson(att);
        a.setStatus("PENDING");
        a.setInitiator("ADMIN");
        a.setAdminApproverId(null);
        a.setCreatedBy(admin.getId());
        a.setCreatedAt(LocalDateTime.now());
        adjustmentMapper.insert(a);
        notificationService.notifyUser(
                task.getUserId(),
                "工时修改待确认",
                "管理员提议将该任务入账工时由 "
                        + oldHours.stripTrailingZeros().toPlainString()
                        + " 小时调整为 "
                        + newHours.stripTrailingZeros().toPlainString()
                        + " 小时。"
                        + notifySummaryTail(reason, reasonHtml, hasAtt)
                        + " 请在「工时协商中心」确认或拒绝；拒绝则仍按原约定执行。",
                "WH_ADJUST",
                a.getId());
        return a;
    }

    @Transactional
    public WorkHourAdjustment createEmployeeRequest(
            Long taskId,
            BigDecimal newHours,
            String reason,
            String reasonHtml,
            String attachmentsJson
    ) {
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
        assertTaskAllowsAdjustmentNegotiation(task);
        if (hasOpenNegotiation(taskId)) {
            throw new BusinessException("该任务已有进行中的工时协商单，请待处理完毕后再申请");
        }
        assertReasonPresent(reason, reasonHtml);

        BigDecimal oldHours = resolveBaselineHours(task);
        String att = normalizeAttachmentsJson(attachmentsJson);
        boolean hasAtt = att != null;

        WorkHourAdjustment a = new WorkHourAdjustment();
        a.setTaskId(taskId);
        a.setUserId(task.getUserId());
        a.setOldHours(oldHours);
        a.setNewHours(newHours);
        a.setReason(reason != null ? reason : "");
        a.setReasonHtml(reasonHtml != null && !reasonHtml.isBlank() ? reasonHtml : null);
        a.setAttachmentsJson(att);
        a.setStatus("PENDING_ADMIN");
        a.setInitiator("EMPLOYEE");
        a.setAdminApproverId(null);
        a.setCreatedBy(uid);
        a.setCreatedAt(LocalDateTime.now());
        adjustmentMapper.insert(a);
        notificationService.notifyAllAdmins(
                "员工申请修改工时",
                "任务 "
                        + taskId
                        + "（"
                        + (task.getTitle() != null ? task.getTitle() : "")
                        + "）提议将入账工时由 "
                        + oldHours.stripTrailingZeros().toPlainString()
                        + " 调整为 "
                        + newHours.stripTrailingZeros().toPlainString()
                        + "，调整单 #"
                        + a.getId()
                        + "。"
                        + notifySummaryTail(reason, reasonHtml, hasAtt)
                        + " 请在「工时协商中心」处理。",
                "WH_ADJUST_REQUEST",
                a.getId());
        return a;
    }

    @Transactional
    public WorkHourAdjustment adminReviewEmployeeRequest(
            Long id, boolean approve, String declineReason, String declineReasonHtml
    ) {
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
            /* 员工发起 + 管理员同意即生效，无需员工再次确认（对方同意即落地） */
            a.setAdminApproverId(admin.getId());
            Task task = taskMapper.selectById(a.getTaskId());
            if (task == null) {
                throw new BusinessException("任务不存在");
            }
            a.setRespondedAt(LocalDateTime.now());
            boolean reopenedFromCompleted = applyConfirmedAdjustment(a, task);
            a.setStatus("CONFIRMED");
            adjustmentMapper.updateById(a);
            String empNotice =
                    reopenedFromCompleted
                            ? "管理员已通过您的工时调整申请。该任务原已完成，现已重新置为「进行中」；新约定工时将等您再次提交审核并由管理员通过后才会写入工时记录。"
                            : "管理员已通过您的工时调整申请，新约定工时已生效；未完成任务将在审核通过时按此约定入账。";
            notificationService.notifyUser(a.getUserId(), "工时调整已生效", empNotice, "WH_ADJUST_DONE", a.getId());
        } else {
            assertReasonPresent(declineReason, declineReasonHtml);
            String plain =
                    declineReason != null && !declineReason.isBlank()
                            ? declineReason.trim()
                            : stripTagsRoughly(declineReasonHtml);
            if (plain.length() > 512) {
                plain = plain.substring(0, 512);
            }
            a.setAdminApproverId(admin.getId());
            a.setRespondedAt(LocalDateTime.now());
            a.setAdminDeclineReason(plain.isEmpty() ? null : plain);
            a.setAdminDeclineReasonHtml(
                    declineReasonHtml != null && !declineReasonHtml.isBlank() ? declineReasonHtml : null);
            a.setStatus("ADMIN_DECLINED");
            adjustmentMapper.updateById(a);
            String tail = notifySummaryTail(declineReason, declineReasonHtml, false);
            notificationService.notifyUser(
                    a.getUserId(),
                    "工时修改申请未通过",
                    ("管理员已驳回申请。" + tail).trim(),
                    "WH_ADJUST_DENIED",
                    a.getId());
        }
        return a;
    }

    /**
     * 发起方在对方未处理前撤回：状态改为 WITHDRAWN，并删除对端收到的待办通知（WH_ADJUST / WH_ADJUST_REQUEST）。
     */
    @Transactional
    public WorkHourAdjustment withdraw(Long id) {
        WorkHourAdjustment a = adjustmentMapper.selectById(id);
        if (a == null) {
            throw new BusinessException("记录不存在");
        }
        Long uid = CurrentUser.id();
        if (!Objects.equals(a.getCreatedBy(), uid)) {
            throw new BusinessException("只能撤回本人发起的协商单");
        }
        if (!List.of("PENDING", "PENDING_ADMIN").contains(a.getStatus())) {
            throw new BusinessException("当前状态不可撤回");
        }
        a.setStatus("WITHDRAWN");
        a.setRespondedAt(LocalDateTime.now());
        adjustmentMapper.updateById(a);
        notificationService.revokeWorkHourNegotiationPendingNotifications(a);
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
    public WorkHourAdjustment respond(
            Long id, boolean confirm, String rejectReason, String rejectReasonHtml
    ) {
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
        boolean reopenedFromCompleted = false;
        if (confirm) {
            a.setStatus("CONFIRMED");
            reopenedFromCompleted = applyConfirmedAdjustment(a, task);
        } else {
            assertReasonPresent(rejectReason, rejectReasonHtml);
            String plain =
                    rejectReason != null && !rejectReason.isBlank()
                            ? rejectReason.trim()
                            : stripTagsRoughly(rejectReasonHtml);
            if (plain.length() > 512) {
                plain = plain.substring(0, 512);
            }
            a.setRespondRejectReason(plain.isEmpty() ? null : plain);
            a.setRespondRejectReasonHtml(
                    rejectReasonHtml != null && !rejectReasonHtml.isBlank() ? rejectReasonHtml : null);
            a.setStatus("REJECTED");
        }
        adjustmentMapper.updateById(a);
        if (confirm) {
            Long notifyTo = a.getAdminApproverId() != null ? a.getAdminApproverId() : a.getCreatedBy();
            String notice =
                    reopenedFromCompleted
                            ? "员工已同意按新工时执行。该任务原已完成，现已重新置为「进行中」；新约定工时将等员工再次提交审核通过后才会写入工时记录。"
                            : "员工已同意按新工时执行；未完成任务将在审核通过时按约定入账。";
            notificationService.notifyUser(
                    notifyTo, "工时调整已处理", notice, "WH_ADJUST_DONE", a.getId());
        } else {
            String stateHint;
            if (TaskStatus.COMPLETED.equals(task.getStatus())) {
                stateHint = "任务当前为已完成状态，仍按当前已入账工时执行。";
            } else if (TaskStatus.PENDING_REVIEW.equals(task.getStatus())) {
                stateHint = "任务在待审核等流程中，仍按原工时约定与要求执行。";
            } else {
                stateHint = "任务仍在进行中，仍按原工时约定与要求执行。";
            }
            String content =
                    "任务「"
                            + task.getTitle()
                            + "」：员工不同意将工时自 "
                            + a.getOldHours().stripTrailingZeros().toPlainString()
                            + " 调整为 "
                            + a.getNewHours().stripTrailingZeros().toPlainString()
                            + "。"
                            + stateHint
                            + notifySummaryTail(a.getRespondRejectReason(), a.getRespondRejectReasonHtml(), false);
            notificationService.notifyAllAdmins("员工未同意工时调整", content, "WH_ADJUST_DONE", a.getId());
        }
        return a;
    }

    private Map<String, Object> userBriefForThread(Long userId) {
        Map<String, Object> m = new HashMap<>();
        if (userId == null) {
            return m;
        }
        m.put("userId", userId);
        User u = userMapper.selectById(userId);
        if (u != null) {
            m.put("userName", u.effectiveDisplayName());
            m.put("userAvatar", u.getAvatar());
        }
        return m;
    }

    private List<Map<String, Object>> buildNegotiationThread(WorkHourAdjustment a) {
        List<Map<String, Object>> list = new ArrayList<>();
        Map<String, Object> proposal = new HashMap<>();
        proposal.put("kind", "PROPOSAL");
        proposal.put("at", a.getCreatedAt());
        proposal.put(
                "label",
                "ADMIN".equals(a.getInitiator()) ? "管理员发起协商" : "员工申请调整工时");
        proposal.putAll(userBriefForThread(a.getCreatedBy()));
        proposal.put("plain", a.getReason());
        proposal.put("html", a.getReasonHtml());
        list.add(proposal);

        if ("REJECTED".equals(a.getStatus())) {
            Map<String, Object> rej = new HashMap<>();
            rej.put("kind", "REJECTED");
            rej.put("at", a.getRespondedAt());
            rej.put("label", "员工拒绝调整");
            rej.putAll(userBriefForThread(a.getUserId()));
            rej.put("plain", a.getRespondRejectReason());
            rej.put("html", a.getRespondRejectReasonHtml());
            list.add(rej);
        } else if ("ADMIN_DECLINED".equals(a.getStatus())) {
            Map<String, Object> dec = new HashMap<>();
            dec.put("kind", "ADMIN_DECLINED");
            dec.put("at", a.getRespondedAt());
            dec.put("label", "管理员驳回申请");
            dec.putAll(userBriefForThread(a.getAdminApproverId()));
            dec.put("plain", a.getAdminDeclineReason());
            dec.put("html", a.getAdminDeclineReasonHtml());
            list.add(dec);
        } else if ("WITHDRAWN".equals(a.getStatus())) {
            Map<String, Object> w = new HashMap<>();
            w.put("kind", "WITHDRAWN");
            w.put("at", a.getRespondedAt());
            w.put("label", "发起方已撤回");
            w.putAll(userBriefForThread(a.getCreatedBy()));
            w.put("plain", "发起方已撤回此协商单，无需再确认或审批。");
            w.put("html", null);
            list.add(w);
        } else if ("CONFIRMED".equals(a.getStatus()) && a.getRespondedAt() != null) {
            Map<String, Object> ok = new HashMap<>();
            ok.put("kind", "AGREED");
            ok.put("at", a.getRespondedAt());
            ok.put("label", "协商已达成一致");
            Long actor =
                    "EMPLOYEE".equals(a.getInitiator()) ? a.getAdminApproverId() : a.getUserId();
            ok.putAll(userBriefForThread(actor));
            String oldS =
                    a.getOldHours() != null ? a.getOldHours().stripTrailingZeros().toPlainString() : "";
            String newS =
                    a.getNewHours() != null ? a.getNewHours().stripTrailingZeros().toPlainString() : "";
            ok.put(
                    "plain",
                    ("ADMIN".equals(a.getInitiator()) ? "员工已确认，约定工时由 " : "管理员已通过申请，约定工时由 ")
                            + oldS
                            + " 小时调整为 "
                            + newS
                            + " 小时。");
            ok.put("html", null);
            list.add(ok);
        }
        return list;
    }

    public Map<String, Object> toApiVo(WorkHourAdjustment a) {
        return toApiVo(a, null);
    }

    public Map<String, Object> toApiVo(WorkHourAdjustment a, Long viewerUserId) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", a.getId());
        m.put("taskId", a.getTaskId());
        m.put("userId", a.getUserId());
        m.put("oldHours", a.getOldHours());
        m.put("newHours", a.getNewHours());
        m.put("reason", a.getReason());
        m.put("reasonHtml", a.getReasonHtml());
        m.put("attachmentsJson", a.getAttachmentsJson());
        m.put("status", a.getStatus());
        m.put("createdAt", a.getCreatedAt());
        m.put("respondedAt", a.getRespondedAt());
        m.put("initiator", a.getInitiator());
        m.put("adminApproverId", a.getAdminApproverId());
        m.put("createdBy", a.getCreatedBy());
        m.put("respondRejectReason", a.getRespondRejectReason());
        m.put("respondRejectReasonHtml", a.getRespondRejectReasonHtml());
        m.put("adminDeclineReason", a.getAdminDeclineReason());
        m.put("adminDeclineReasonHtml", a.getAdminDeclineReasonHtml());
        Task t = taskMapper.selectById(a.getTaskId());
        m.put("taskTitle", t != null ? t.getTitle() : null);
        User emp = userMapper.selectById(a.getUserId());
        if (emp != null) {
            m.put("employeeName", emp.effectiveDisplayName());
            m.put("employeeAvatar", emp.getAvatar());
        }
        User creator = userMapper.selectById(a.getCreatedBy());
        if (creator != null) {
            m.put("createdByName", creator.effectiveDisplayName());
            m.put("createdByAvatar", creator.getAvatar());
        }
        if (a.getAdminApproverId() != null) {
            User adm = userMapper.selectById(a.getAdminApproverId());
            if (adm != null) {
                m.put("adminApproverName", adm.effectiveDisplayName());
                m.put("adminApproverAvatar", adm.getAvatar());
            }
        }
        m.put("negotiationThread", buildNegotiationThread(a));
        if (viewerUserId != null) {
            boolean canWithdraw =
                    ("PENDING".equals(a.getStatus()) || "PENDING_ADMIN".equals(a.getStatus()))
                            && Objects.equals(a.getCreatedBy(), viewerUserId);
            m.put("canWithdraw", canWithdraw);
        }
        return m;
    }

    public WorkHourAdjustment getVisible(Long id, Long viewerUserId, boolean admin) {
        WorkHourAdjustment a = adjustmentMapper.selectById(id);
        if (a == null) {
            throw new BusinessException("记录不存在");
        }
        if (!admin && !Objects.equals(a.getUserId(), viewerUserId)) {
            throw new BusinessException("记录不存在");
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
            q.and(
                    w ->
                            w.like(WorkHourAdjustment::getReason, keyword)
                                    .or()
                                    .like(WorkHourAdjustment::getReasonHtml, keyword)
                                    .or()
                                    .like(WorkHourAdjustment::getRespondRejectReason, keyword)
                                    .or()
                                    .like(WorkHourAdjustment::getRespondRejectReasonHtml, keyword)
                                    .or()
                                    .like(WorkHourAdjustment::getAdminDeclineReason, keyword)
                                    .or()
                                    .like(WorkHourAdjustment::getAdminDeclineReasonHtml, keyword));
        }
        q.orderByDesc(WorkHourAdjustment::getId);
        return adjustmentMapper.selectPage(new Page<>(page, size), q);
    }
}
