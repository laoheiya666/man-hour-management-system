package com.workhours.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.R;
import com.workhours.constant.Roles;
import com.workhours.constant.WorkbenchPeriod;
import com.workhours.entity.Task;
import com.workhours.entity.TaskFile;
import com.workhours.entity.TaskTerminationRequest;
import com.workhours.entity.User;
import com.workhours.mapper.UserMapper;
import com.workhours.service.TaskService;
import com.workhours.util.CurrentUser;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/tasks")
@RequiredArgsConstructor
public class TaskController {

    private final TaskService taskService;
    private final UserMapper userMapper;

    /**
     * 员工工作台统计；period：DAY|MONTH|QUARTER|YEAR|ALL（默认 DAY），控制入账工时与完成任务数的统计窗口
     */
    @GetMapping("/me/workbench")
    @PreAuthorize("hasRole('USER')")
    public R<Map<String, Object>> myWorkbench(@RequestParam(defaultValue = "DAY") String period) {
        return R.ok(taskService.employeeWorkbenchStats(CurrentUser.id(), WorkbenchPeriod.fromParam(period)));
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> getOne(@PathVariable Long id) {
        taskService.assertCanView(id, CurrentUser.id());
        Task t = taskService.get(id);
        User viewer = userMapper.selectById(CurrentUser.id());
        if (viewer != null && Roles.USER.equals(viewer.getRole())) {
            return R.ok(taskService.toEmployeeDetailVo(t));
        }
        return R.ok(taskService.toDetailVo(t));
    }

    @GetMapping
    public R<Map<String, Object>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Long assigneeId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String projectKeyword,
            @RequestParam(required = false) Boolean activeOnly,
            @RequestParam(required = false) Boolean negotiationPick,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortOrder,
            @RequestParam(required = false) String createdFrom,
            @RequestParam(required = false) String createdTo
    ) {
        User viewer = userMapper.selectById(CurrentUser.id());
        boolean employeeList = viewer != null && Roles.USER.equals(viewer.getRole());
        if (employeeList) {
            assigneeId = CurrentUser.id();
        }
        Page<Task> p =
                taskService.page(
                        page,
                        size,
                        projectId,
                        assigneeId,
                        status,
                        keyword,
                        projectKeyword,
                        activeOnly,
                        negotiationPick,
                        sortBy,
                        sortOrder,
                        createdFrom,
                        createdTo);
        Map<String, Object> res = new HashMap<>();
        if (employeeList) {
            res.put("records", p.getRecords().stream().map(taskService::toEmployeeVo).collect(Collectors.toList()));
        } else {
            List<Task> rec = p.getRecords();
            Set<Long> ids = rec.stream().map(Task::getId).collect(Collectors.toSet());
            Map<Long, TaskTerminationRequest> pend = taskService.findPendingTerminationByTaskIds(ids);
            res.put(
                    "records",
                    rec.stream()
                            .map(
                                    t -> {
                                        Map<String, Object> m = taskService.toVo(t);
                                        taskService.addPendingTerminationToVo(m, t.getId(), pend);
                                        return m;
                                    })
                            .collect(Collectors.toList()));
        }
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        Task t = taskService.create(body);
        return R.ok(taskService.toVo(t));
    }

    private Map<String, Object> voForCurrentViewer(Task t) {
        User viewer = userMapper.selectById(CurrentUser.id());
        if (viewer != null && Roles.USER.equals(viewer.getRole())) {
            return taskService.toEmployeeVo(t);
        }
        return taskService.toVo(t);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Task t = taskService.update(id, body);
        return R.ok(taskService.toVo(t));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> delete(@PathVariable Long id) {
        taskService.delete(id);
        return R.ok();
    }

    @PostMapping("/{id}/accept")
    public R<Map<String, Object>> accept(@PathVariable Long id) {
        return R.ok(voForCurrentViewer(taskService.accept(id, CurrentUser.id())));
    }

    @PostMapping("/{id}/reject")
    public R<Map<String, Object>> reject(@PathVariable Long id, @RequestBody RejectBody body) {
        return R.ok(voForCurrentViewer(taskService.reject(id, CurrentUser.id(), body.getReason())));
    }

    @PostMapping("/{id}/reject/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> approveReject(@PathVariable Long id, @RequestBody ApproveBody body) {
        return R.ok(
                taskService.toVo(
                        taskService.approveEmployeeReject(
                                id,
                                body.isApprove(),
                                body.getUsePreviousSendBackMessage(),
                                body.getSendBackMessageHtml())));
    }

    @PostMapping("/{id}/delay")
    public R<Map<String, Object>> requestDelay(@PathVariable Long id, @RequestBody(required = false) DelayRequestBody body) {
        Integer mins = body != null ? body.getRequestedMinutes() : null;
        return R.ok(voForCurrentViewer(taskService.requestDelay(id, CurrentUser.id(), mins)));
    }

    @PostMapping("/{id}/delay/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> approveDelay(@PathVariable Long id, @RequestBody DelayApproveBody body) {
        return R.ok(taskService.toVo(taskService.approveDelayRequest(id, body.isApprove(), body.getApprovedMinutes())));
    }

    @PostMapping("/{id}/resume")
    public R<Map<String, Object>> resume(@PathVariable Long id) {
        return R.ok(voForCurrentViewer(taskService.resume(id, CurrentUser.id())));
    }

    @PostMapping("/{id}/attach")
    public R<Map<String, Object>> attach(@PathVariable Long id, @RequestBody AttachBody body) {
        TaskFile f =
                taskService.attach(
                        id,
                        CurrentUser.id(),
                        body.getHash(),
                        body.getFileType(),
                        body.getOriginalName(),
                        body.getSize() != null ? body.getSize() : 0L);
        Map<String, Object> m = new HashMap<>();
        m.put("id", f.getId());
        return R.ok(m);
    }

    @DeleteMapping("/{id}/files/{fileId}")
    public R<Void> deleteDraftFile(@PathVariable Long id, @PathVariable Long fileId) {
        taskService.deleteDraftAttachment(id, fileId, CurrentUser.id());
        return R.ok();
    }

    @PostMapping("/{id}/submit")
    public R<Map<String, Object>> submit(@PathVariable Long id, @RequestBody(required = false) SubmitBody body) {
        String html = body != null && body.getDeliveryHtml() != null ? body.getDeliveryHtml() : "";
        return R.ok(voForCurrentViewer(taskService.submitForReview(id, CurrentUser.id(), html)));
    }

    @PostMapping("/{id}/withdraw-submission")
    public R<Map<String, Object>> withdrawSubmission(@PathVariable Long id) {
        taskService.withdrawSubmission(id, CurrentUser.id());
        Task t = taskService.get(id);
        User viewer = userMapper.selectById(CurrentUser.id());
        if (viewer != null && Roles.USER.equals(viewer.getRole())) {
            return R.ok(taskService.toEmployeeDetailVo(t));
        }
        return R.ok(taskService.toDetailVo(t));
    }

    @PostMapping("/{id}/review/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> reviewApprove(@PathVariable Long id) {
        return R.ok(taskService.toVo(taskService.approveReview(id)));
    }

    @PostMapping("/{id}/review/send-back")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> sendBack(@PathVariable Long id, @RequestBody SendBackBody body) {
        LocalDateTime dl = body.getReworkDeadline() != null ? LocalDateTime.parse(body.getReworkDeadline().replace(" ", "T")) : null;
        return R.ok(
                taskService.toVo(
                        taskService.sendBack(
                                id, body.getReason(), dl, body.isPreserveExistingWorklog())));
    }

    @PostMapping("/{id}/review/undo-send-back")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> undoSendBack(@PathVariable Long id) {
        return R.ok(taskService.toVo(taskService.undoSendBack(id)));
    }

    @GetMapping("/{id}/remain")
    public R<Map<String, Object>> remain(@PathVariable Long id) {
        return R.ok(taskService.remainInfo(id, CurrentUser.id()));
    }

    @PostMapping("/{id}/withdraw")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> withdraw(
            @PathVariable Long id, @RequestBody(required = false) DirectWithdrawBody body) {
        String remark = body != null ? body.getRemark() : null;
        return R.ok(taskService.toVo(taskService.withdrawByAdmin(id, remark)));
    }

    /** 已接收后：申请撤销或删除，由负责人审批 */
    @PostMapping("/{id}/termination-request")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> createTerminationRequest(
            @PathVariable Long id, @RequestBody TerminationRequestCreateBody b) {
        TaskTerminationRequest r =
                taskService.createTerminationRequest(id, b.getKind(), b.getReason());
        Map<String, Object> m = new HashMap<>();
        m.put("id", r.getId());
        m.put("taskId", r.getTaskId());
        m.put("kind", r.getKind());
        m.put("status", r.getStatus());
        m.put("createdAt", r.getCreatedAt());
        return R.ok(m);
    }

    @PostMapping("/termination-requests/{requestId}/respond")
    @PreAuthorize("hasRole('USER')")
    public R<Map<String, Object>> respondTerminationRequest(
            @PathVariable Long requestId, @RequestBody TerminationRespondBody body) {
        return R.ok(
                taskService.respondToTerminationRequest(
                        requestId, CurrentUser.id(), body.isApprove(), body.getReason()));
    }

    @PostMapping("/{id}/remind")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> remind(@PathVariable Long id) {
        return R.ok(taskService.toVo(taskService.remindAssignee(id)));
    }

    @PostMapping("/{id}/attach-admin")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> attachAdmin(@PathVariable Long id, @RequestBody AttachBody body) {
        taskService.attachAsAdmin(
                id,
                body.getHash(),
                body.getFileType(),
                body.getOriginalName(),
                body.getSize() != null ? body.getSize() : 0L);
        return R.ok();
    }

    @Data
    public static class RejectBody {
        private String reason;
    }

    @Data
    public static class ApproveBody {
        private boolean approve;
        /**
         * 打回后员工申请不接受，管理员「拒绝」时：为 true 则沿用 last_admin_send_back_content
         * 作为当前打回说明；与 {@code sendBackMessageHtml} 二选一（由服务层校验收敛）。
         */
        private Boolean usePreviousSendBackMessage;
        /** 管理员在拒绝员工不接受打回时，填写的新打回说明（富文本，可为空当 usePrevious 为 true） */
        private String sendBackMessageHtml;
    }

    @Data
    public static class AttachBody {
        private String hash;
        private String fileType;
        private String originalName;
        private Long size;
    }

    @Data
    public static class SendBackBody {
        private String reason;
        private String reworkDeadline;
        /** 仅「已完成」打回有效：保留原 work_log，再次审核通过时不新增记录、不改变记录时间 */
        private boolean preserveExistingWorklog;
    }

    @Data
    public static class DelayRequestBody {
        /** 申请延长分钟数，默认 15，范围 15–30 */
        private Integer requestedMinutes;
    }

    @Data
    public static class DelayApproveBody {
        private boolean approve;
        /** 通过时实际延长分钟数，默认采用员工申请值，范围 15–30 */
        private Integer approvedMinutes;
    }

    @Data
    public static class SubmitBody {
        private String deliveryHtml;
    }

    @Data
    public static class DirectWithdrawBody {
        /** 仅待接收直撤时可选 */
        private String remark;
    }

    @Data
    public static class TerminationRequestCreateBody {
        /** WITHDRAW 或 DELETE */
        private String kind;
        private String reason;
    }

    @Data
    public static class TerminationRespondBody {
        private boolean approve;
        /** 拒绝时必填 */
        private String reason;
    }
}
