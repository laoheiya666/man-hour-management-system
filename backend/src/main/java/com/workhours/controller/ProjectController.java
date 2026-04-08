package com.workhours.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.R;
import com.workhours.entity.Project;
import com.workhours.service.ProjectService;
import com.workhours.util.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/projects")
@RequiredArgsConstructor
public class ProjectController {

    private final ProjectService projectService;

    @GetMapping
    public R<Map<String, Object>> list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) Integer levelMin,
            @RequestParam(required = false) Integer levelMax,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdFrom,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate createdTo,
            @RequestParam(required = false) String sortBy,
            @RequestParam(required = false) String sortOrder,
            /** UNASSIGNED | ASSIGNED | ALL（或其它非前两者则不筛） */
            @RequestParam(required = false) String assignmentStatus
    ) {
        LocalDateTime from = createdFrom != null ? createdFrom.atStartOfDay() : null;
        LocalDateTime to = createdTo != null ? createdTo.atTime(23, 59, 59) : null;
        String ast = assignmentStatus;
        if (ast != null && "ALL".equalsIgnoreCase(ast.trim())) {
            ast = null;
        }
        Page<Project> pr = projectService.page(page, size, keyword, categoryId, levelMin, levelMax, from, to, sortBy, sortOrder, ast);
        Map<String, Object> res = new HashMap<>();
        res.put("records", pr.getRecords().stream().map(projectService::toVo).collect(Collectors.toList()));
        res.put("total", pr.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @GetMapping("/{id}")
    public R<Map<String, Object>> getOne(@PathVariable Long id) {
        Project p = projectService.get(id);
        return R.ok(projectService.toVoWithFiles(p));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> create(@RequestBody Map<String, Object> body) {
        Project p = projectService.create(body, CurrentUser.id());
        return R.ok(projectService.toVoWithFiles(p));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        Project p = projectService.update(id, body);
        return R.ok(projectService.toVoWithFiles(p));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> delete(@PathVariable Long id) {
        projectService.delete(id);
        return R.ok();
    }
}
