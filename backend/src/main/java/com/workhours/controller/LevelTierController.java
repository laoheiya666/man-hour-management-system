package com.workhours.controller;

import com.workhours.common.R;
import com.workhours.entity.LevelTier;
import com.workhours.service.LevelTierService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/level-tiers")
@RequiredArgsConstructor
public class LevelTierController {

    private final LevelTierService levelTierService;

    @GetMapping("/all")
    @PreAuthorize("hasRole('ADMIN')")
    public R<List<Map<String, Object>>> all() {
        return R.ok(levelTierService.listAllOrdered().stream().map(levelTierService::toVo).collect(Collectors.toList()));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> create(@RequestBody TierBody body) {
        LevelTier t = levelTierService.create(body.getSortOrder(), body.getLabel(), body.getBandMin(), body.getBandMax());
        return R.ok(levelTierService.toVo(t));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> update(@PathVariable Long id, @RequestBody TierBody body) {
        LevelTier t = levelTierService.update(id, body.getSortOrder(), body.getLabel(), body.getBandMin(), body.getBandMax());
        return R.ok(levelTierService.toVo(t));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Void> delete(@PathVariable Long id) {
        levelTierService.delete(id);
        return R.ok();
    }

    @Data
    public static class TierBody {
        private Integer sortOrder;
        private String label;
        private Integer bandMin;
        private Integer bandMax;
    }
}
