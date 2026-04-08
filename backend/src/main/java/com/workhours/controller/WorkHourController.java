package com.workhours.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.R;
import com.workhours.entity.WorkLog;
import com.workhours.service.SystemSettingService;
import com.workhours.service.WorkHourExcelExportService;
import com.workhours.service.WorkHourQueryService;
import com.workhours.service.WorkLogAdminService;
import com.workhours.util.CurrentUser;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/work-hours")
@RequiredArgsConstructor
public class WorkHourController {

    private final WorkHourQueryService workHourQueryService;
    private final WorkLogAdminService workLogAdminService;
    private final WorkHourExcelExportService workHourExcelExportService;
    private final SystemSettingService systemSettingService;

    @GetMapping
    public R<Map<String, Object>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Long taskId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String taskTitle,
            @RequestParam(required = false) String projectTitle,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate projectCreatedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate projectCreatedTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate taskAssignedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate taskAssignedTo,
            @RequestParam(required = false) String assigneeKeyword,
            @RequestParam(required = false) Integer reworkRound,
            @RequestParam(required = false) BigDecimal hoursMin,
            @RequestParam(required = false) BigDecimal hoursMax,
            @RequestParam(required = false) String remark,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo
    ) {
        Long uid = CurrentUser.id();
        boolean admin = workHourQueryService.isAdmin(uid);
        LocalDateTime recordFrom = createdFrom != null ? createdFrom.atStartOfDay() : null;
        LocalDateTime recordTo = createdTo != null ? createdTo.atTime(23, 59, 59) : null;
        LocalDateTime projFrom = projectCreatedFrom != null ? projectCreatedFrom.atStartOfDay() : null;
        LocalDateTime projTo = projectCreatedTo != null ? projectCreatedTo.atTime(23, 59, 59) : null;
        LocalDateTime asgFrom = taskAssignedFrom != null ? taskAssignedFrom.atStartOfDay() : null;
        LocalDateTime asgTo = taskAssignedTo != null ? taskAssignedTo.atTime(23, 59, 59) : null;
        Page<Map<String, Object>> p = workHourQueryService.pageEnriched(
                page,
                size,
                userId,
                taskId,
                keyword,
                taskTitle,
                projectTitle,
                projFrom,
                projTo,
                asgFrom,
                asgTo,
                assigneeKeyword,
                reworkRound,
                hoursMin,
                hoursMax,
                remark,
                recordFrom,
                recordTo,
                uid,
                admin);
        Map<String, Object> res = new HashMap<>();
        res.put("records", p.getRecords());
        res.put("total", p.getTotal());
        res.put("content", p.getRecords());
        return R.ok(res);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> create(@RequestBody WorkLogCreateBody body) {
        WorkLog wl = workLogAdminService.create(
                body.taskId(), body.hours(), defaultRemark(body.remark()), body.isRework(), CurrentUser.id());
        return R.ok(workHourQueryService.enrichOne(wl));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> update(@PathVariable Long id, @RequestBody WorkLogPatchBody body) {
        WorkLog wl = workLogAdminService.updateRemarkOnly(id, body.remark(), CurrentUser.id());
        return R.ok(workHourQueryService.enrichOne(wl));
    }

    @GetMapping("/export")
    @PreAuthorize("hasRole('ADMIN')")
    public void exportExcel(
            @RequestParam(defaultValue = "full") String mode,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) Long taskId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String taskTitle,
            @RequestParam(required = false) String projectTitle,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate projectCreatedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate projectCreatedTo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate taskAssignedFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate taskAssignedTo,
            @RequestParam(required = false) String assigneeKeyword,
            @RequestParam(required = false) Integer reworkRound,
            @RequestParam(required = false) BigDecimal hoursMin,
            @RequestParam(required = false) BigDecimal hoursMax,
            @RequestParam(required = false) String remark,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo,
            HttpServletResponse response
    ) throws IOException {
        Long uid = CurrentUser.id();
        LocalDateTime recordFrom = createdFrom != null ? createdFrom.atStartOfDay() : null;
        LocalDateTime recordTo = createdTo != null ? createdTo.atTime(23, 59, 59) : null;
        LocalDateTime projFrom = projectCreatedFrom != null ? projectCreatedFrom.atStartOfDay() : null;
        LocalDateTime projTo = projectCreatedTo != null ? projectCreatedTo.atTime(23, 59, 59) : null;
        LocalDateTime asgFrom = taskAssignedFrom != null ? taskAssignedFrom.atStartOfDay() : null;
        LocalDateTime asgTo = taskAssignedTo != null ? taskAssignedTo.atTime(23, 59, 59) : null;
        List<Map<String, Object>> rows = workHourQueryService.listAllEnrichedForExport(
                userId,
                taskId,
                keyword,
                taskTitle,
                projectTitle,
                projFrom,
                projTo,
                asgFrom,
                asgTo,
                assigneeKeyword,
                reworkRound,
                hoursMin,
                hoursMax,
                remark,
                recordFrom,
                recordTo,
                uid,
                true);
        List<String> simpleKeys = systemSettingService.getWorkHourSimpleExportColumnKeys();
        String suffix = "simple".equalsIgnoreCase(mode) ? "-简版" : "-完整版";
        String fn = URLEncoder.encode("工时记录导出" + suffix + ".xlsx", StandardCharsets.UTF_8).replace("+", "%20");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + fn);
        workHourExcelExportService.write(response.getOutputStream(), mode, simpleKeys, rows);
    }

    private static String defaultRemark(String remark) {
        return remark == null ? "" : remark;
    }

    public record WorkLogCreateBody(Long taskId, BigDecimal hours, String remark, Boolean isRework) {}

    public record WorkLogPatchBody(String remark) {}
}
