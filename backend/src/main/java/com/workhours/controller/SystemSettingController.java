package com.workhours.controller;

import com.workhours.common.R;
import com.workhours.service.SystemSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/admin/system-settings")
@RequiredArgsConstructor
public class SystemSettingController {

    private final SystemSettingService systemSettingService;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, String>> list() {
        return R.ok(systemSettingService.listAll());
    }

    @PutMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, String>> update(@RequestBody Map<String, String> body) {
        return R.ok(systemSettingService.patch(body));
    }
}
