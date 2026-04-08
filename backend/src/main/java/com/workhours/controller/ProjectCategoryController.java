package com.workhours.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.R;
import com.workhours.entity.ProjectCategory;
import com.workhours.service.ProjectCategoryService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/project-categories")
@RequiredArgsConstructor
public class ProjectCategoryController {

    private final ProjectCategoryService projectCategoryService;

    /** 下拉用：全部列表，无分页 */
    @GetMapping("/all")
    public R<List<Map<String, Object>>> all() {
        return R.ok(projectCategoryService.listAll().stream()
                .map(projectCategoryService::toVo)
                .collect(Collectors.toList()));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String keyword
    ) {
        Page<ProjectCategory> p = projectCategoryService.page(page, size, keyword);
        Map<String, Object> res = new HashMap<>();
        res.put("records", p.getRecords().stream().map(projectCategoryService::toVo).collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> create(@RequestBody CatBody body) {
        ProjectCategory c = projectCategoryService.create(body.getName(), body.getDefaultStdHours(), body.getSortOrder(), body.getIsOther());
        return R.ok(projectCategoryService.toVo(c));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> update(@PathVariable Long id, @RequestBody CatBody body) {
        ProjectCategory c = projectCategoryService.update(id, body.getName(), body.getDefaultStdHours(), body.getSortOrder(), body.getIsOther());
        return R.ok(projectCategoryService.toVo(c));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> delete(@PathVariable Long id) {
        projectCategoryService.delete(id);
        return R.ok();
    }

    @Data
    public static class CatBody {
        private String name;
        private BigDecimal defaultStdHours;
        private Integer sortOrder;
        private Boolean isOther;
    }
}
