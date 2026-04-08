package com.workhours.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.R;
import com.workhours.entity.WorkHourAdjustment;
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

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<WorkHourAdjustment> create(@RequestBody CreateBody body) {
        return R.ok(workHourAdjustmentService.createRequest(body.getTaskId(), body.getNewHours(), body.getReason()));
    }

    @PostMapping("/employee-request")
    public R<WorkHourAdjustment> employeeRequest(@RequestBody EmployeeRequestBody body) {
        return R.ok(workHourAdjustmentService.createEmployeeRequest(body.getTaskId(), body.getNewHours(), body.getReason()));
    }

    @PostMapping("/{id}/admin-review")
    @PreAuthorize("hasRole('ADMIN')")
    public R<WorkHourAdjustment> adminReview(@PathVariable Long id, @RequestBody AdminReviewBody body) {
        return R.ok(workHourAdjustmentService.adminReviewEmployeeRequest(id, body.isApprove(), body.getDeclineReason()));
    }

    @GetMapping("/my-requests")
    public R<Map<String, Object>> myRequests(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size
    ) {
        Page<WorkHourAdjustment> p = workHourAdjustmentService.pageMyEmployeeRequests(CurrentUser.id(), page, size);
        Map<String, Object> res = new HashMap<>();
        res.put("records", p.getRecords());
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
        res.put("records", p.getRecords());
        res.put("total", p.getTotal());
        res.put("content", p.getRecords());
        return R.ok(res);
    }

    @PostMapping("/{id}/respond")
    public R<WorkHourAdjustment> respond(@PathVariable Long id, @RequestBody RespondBody body) {
        return R.ok(workHourAdjustmentService.respond(id, body.isConfirm()));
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
        res.put("records", p.getRecords().stream().map(this::toVo).collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    private Map<String, Object> toVo(WorkHourAdjustment a) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", a.getId());
        m.put("taskId", a.getTaskId());
        m.put("userId", a.getUserId());
        m.put("oldHours", a.getOldHours());
        m.put("newHours", a.getNewHours());
        m.put("reason", a.getReason());
        m.put("status", a.getStatus());
        m.put("createdAt", a.getCreatedAt());
        m.put("initiator", a.getInitiator());
        m.put("adminApproverId", a.getAdminApproverId());
        return m;
    }

    @Data
    public static class CreateBody {
        private Long taskId;
        private BigDecimal newHours;
        private String reason;
    }

    @Data
    public static class EmployeeRequestBody {
        private Long taskId;
        private BigDecimal newHours;
        private String reason;
    }

    @Data
    public static class AdminReviewBody {
        private boolean approve;
        private String declineReason;
    }

    @Data
    public static class RespondBody {
        private boolean confirm;
    }
}
