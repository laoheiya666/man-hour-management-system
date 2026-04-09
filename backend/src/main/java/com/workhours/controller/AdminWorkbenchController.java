package com.workhours.controller;

import com.workhours.common.R;
import com.workhours.constant.WorkbenchPeriod;
import com.workhours.service.TaskService;
import com.workhours.service.UserService;
import com.workhours.util.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/workbench")
@RequiredArgsConstructor
public class AdminWorkbenchController {

    private final TaskService taskService;
    private final UserService userService;

    /**
     * 全员汇总：任务结构、可选窗口入账工时/完成数（period：DAY|MONTH|QUARTER|YEAR|ALL，默认 DAY）、近 6
     * 月图表
     */
    @GetMapping("/global")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> global(@RequestParam(defaultValue = "DAY") String period) {
        return R.ok(taskService.adminGlobalWorkbenchStats(WorkbenchPeriod.fromParam(period)));
    }

    /** 管理员本人账号（若有任务/工时）的同构统计，便于与员工大屏对照 */
    @GetMapping("/me")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> me(@RequestParam(defaultValue = "DAY") String period) {
        return R.ok(taskService.employeeWorkbenchStats(CurrentUser.id(), WorkbenchPeriod.fromParam(period)));
    }

    /** 指定员工：与员工工作台同构统计（数据大屏「指定员工」） */
    @GetMapping("/employee/{userId}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> employee(
            @PathVariable Long userId, @RequestParam(defaultValue = "DAY") String period) {
        userService.getById(userId);
        return R.ok(taskService.employeeWorkbenchStats(userId, WorkbenchPeriod.fromParam(period)));
    }
}
