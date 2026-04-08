package com.workhours.controller;

import com.workhours.common.R;
import com.workhours.service.SystemSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 登录用户可读：任务状态与项目分配状态的展示配置（颜色、排序仅服务端列表使用排序）。
 */
@RestController
@RequestMapping("/api/display-settings")
@RequiredArgsConstructor
public class DisplaySettingsController {

    private final SystemSettingService systemSettingService;

    @GetMapping
    public R<Map<String, Object>> list() {
        return R.ok(systemSettingService.getDisplaySettingsForClient());
    }
}
