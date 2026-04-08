package com.workhours.controller;

import com.workhours.service.MockDataSeedService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 管理员手动触发模拟数据写入（与启动时 {@code app.mock-data.enabled} 相同逻辑，幂等）。
 */
@RestController
@RequestMapping("/api/admin/mock-data")
@RequiredArgsConstructor
public class MockDataController {

    private final MockDataSeedService mockDataSeedService;

    @PostMapping("/seed")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> seed() {
        boolean before = mockDataSeedService.mockProjectsAlreadySeeded();
        mockDataSeedService.seedIfNeeded();
        boolean after = mockDataSeedService.mockProjectsAlreadySeeded();
        boolean wrote = !before && after;
        return ResponseEntity.ok(Map.of(
                "skipped", before,
                "wroteThisCall", wrote,
                "message", before ? "模拟数据已存在，未重复写入。" : (wrote ? "已写入 100 项目 / 10 用户 / 50 任务。" : "未写入（可能缺少管理员账号或执行失败），请查看日志。")
        ));
    }
}
