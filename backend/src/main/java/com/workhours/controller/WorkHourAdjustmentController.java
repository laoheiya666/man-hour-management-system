package com.workhours.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.R;
import com.workhours.constant.Roles;
import com.workhours.entity.User;
import com.workhours.entity.WorkHourAdjustment;
import com.workhours.mapper.UserMapper;
import com.workhours.service.WorkHourAdjustmentService;
import com.workhours.util.CurrentUser;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/work-hour-adjustments")
@RequiredArgsConstructor
public class WorkHourAdjustmentController {

    private final WorkHourAdjustmentService workHourAdjustmentService;
    private final UserMapper userMapper;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> create(@RequestBody CreateBody body) {
        WorkHourAdjustment a =
                workHourAdjustmentService.createRequest(
                        body.getTaskId(),
                        body.getNewHours(),
                        body.getReason(),
                        body.getReasonHtml(),
                        body.getAttachmentsJson());
        return R.ok(workHourAdjustmentService.toApiVo(a, CurrentUser.id()));
    }

    @PostMapping("/employee-request")
    public R<Map<String, Object>> employeeRequest(@RequestBody EmployeeRequestBody body) {
        WorkHourAdjustment a =
                workHourAdjustmentService.createEmployeeRequest(
                        body.getTaskId(),
                        body.getNewHours(),
                        body.getReason(),
                        body.getReasonHtml(),
                        body.getAttachmentsJson());
        return R.ok(workHourAdjustmentService.toApiVo(a, CurrentUser.id()));
    }

    @PostMapping("/{id}/admin-review")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> adminReview(@PathVariable Long id, @RequestBody AdminReviewBody body) {
        WorkHourAdjustment a =
                workHourAdjustmentService.adminReviewEmployeeRequest(
                        id,
                        body.isApprove(),
                        body.getDeclineReason(),
                        body.getDeclineReasonHtml());
        return R.ok(workHourAdjustmentService.toApiVo(a, CurrentUser.id()));
    }

    @GetMapping("/my-requests")
    public R<Map<String, Object>> myRequests(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size
    ) {
        Page<WorkHourAdjustment> p = workHourAdjustmentService.pageMyEmployeeRequests(CurrentUser.id(), page, size);
        Map<String, Object> res = new HashMap<>();
        res.put(
                "records",
                p.getRecords().stream()
                        .map((x) -> workHourAdjustmentService.toApiVo(x, CurrentUser.id()))
                        .collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @GetMapping("/pending")
    public R<Map<String, Object>> pending(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size
    ) {
        Page<WorkHourAdjustment> p = workHourAdjustmentService.pageForUser(CurrentUser.id(), page, size);
        Map<String, Object> res = new HashMap<>();
        res.put(
                "records",
                p.getRecords().stream()
                        .map((x) -> workHourAdjustmentService.toApiVo(x, CurrentUser.id()))
                        .collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> detail(@PathVariable Long id) {
        User viewer = userMapper.selectById(CurrentUser.id());
        boolean admin = viewer != null && Roles.ADMIN.equals(viewer.getRole());
        WorkHourAdjustment a = workHourAdjustmentService.getVisible(id, CurrentUser.id(), admin);
        return R.ok(workHourAdjustmentService.toApiVo(a, CurrentUser.id()));
    }

    @PostMapping("/{id}/respond")
    public R<Map<String, Object>> respond(@PathVariable Long id, @RequestBody RespondBody body) {
        WorkHourAdjustment a =
                workHourAdjustmentService.respond(
                        id,
                        body.isConfirm(),
                        body.getRejectReason(),
                        body.getRejectReasonHtml());
        return R.ok(workHourAdjustmentService.toApiVo(a, CurrentUser.id()));
    }

    @PostMapping("/{id}/withdraw")
    public R<Map<String, Object>> withdraw(@PathVariable Long id) {
        WorkHourAdjustment a = workHourAdjustmentService.withdraw(id);
        return R.ok(workHourAdjustmentService.toApiVo(a, CurrentUser.id()));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> listAdmin(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long taskId,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String keyword
    ) {
        Page<WorkHourAdjustment> p = workHourAdjustmentService.pageAdmin(page, size, status, taskId, userId, keyword);
        Map<String, Object> res = new HashMap<>();
        res.put(
                "records",
                p.getRecords().stream()
                        .map((x) -> workHourAdjustmentService.toApiVo(x, CurrentUser.id()))
                        .collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @Data
    public static class CreateBody {
        private Long taskId;
        private BigDecimal newHours;
        private String reason;
        private String reasonHtml;
        private String attachmentsJson;
    }

    @Data
    public static class EmployeeRequestBody {
        private Long taskId;
        private BigDecimal newHours;
        private String reason;
        private String reasonHtml;
        private String attachmentsJson;
    }

    @Data
    public static class AdminReviewBody {
        private boolean approve;
        private String declineReason;
        private String declineReasonHtml;
    }

    @Data
    public static class RespondBody {
        private boolean confirm;
        private String rejectReason;
        private String rejectReasonHtml;
    }
}
