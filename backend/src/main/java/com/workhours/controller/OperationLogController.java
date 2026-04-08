package com.workhours.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.R;
import com.workhours.entity.OperationLog;
import com.workhours.mapper.OperationLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/operation-logs")
@RequiredArgsConstructor
public class OperationLogController {

    private final OperationLogMapper operationLogMapper;

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> page(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "15") int size,
            @RequestParam(required = false) String keyword
    ) {
        LambdaQueryWrapper<OperationLog> q = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            q.and(w -> w.like(OperationLog::getAction, keyword)
                    .or().like(OperationLog::getUsername, keyword)
                    .or().like(OperationLog::getDetail, keyword));
        }
        q.orderByDesc(OperationLog::getCreatedAt);
        Page<OperationLog> p = operationLogMapper.selectPage(new Page<>(page, size), q);
        Map<String, Object> res = new HashMap<>();
        res.put("records", p.getRecords().stream().map(this::toVo).collect(Collectors.toList()));
        res.put("total", p.getTotal());
        res.put("content", res.get("records"));
        return R.ok(res);
    }

    private Map<String, Object> toVo(OperationLog o) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", o.getId());
        m.put("userId", o.getUserId());
        m.put("username", o.getUsername());
        m.put("action", o.getAction());
        m.put("detail", o.getDetail());
        m.put("ip", o.getIp());
        m.put("createdAt", o.getCreatedAt());
        return m;
    }
}
