package com.workhours.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workhours.common.R;
import com.workhours.entity.Project;
import com.workhours.entity.Task;
import com.workhours.entity.User;
import com.workhours.mapper.ProjectMapper;
import com.workhours.mapper.TaskMapper;
import com.workhours.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/reports")
@RequiredArgsConstructor
public class ReportController {

    private final UserMapper userMapper;
    private final ProjectMapper projectMapper;
    private final TaskMapper taskMapper;

    @GetMapping("/summary")
    @PreAuthorize("hasRole('ADMIN')")
    public R<Map<String, Object>> summary() {
        Map<String, Object> m = new HashMap<>();
        m.put("userCount", userMapper.selectCount(new LambdaQueryWrapper<User>()));
        m.put("projectCount", projectMapper.selectCount(new LambdaQueryWrapper<Project>()));
        m.put("taskCount", taskMapper.selectCount(new LambdaQueryWrapper<Task>()));
        m.put("completedTaskCount", taskMapper.selectCount(new LambdaQueryWrapper<Task>().eq(Task::getStatus, "COMPLETED")));
        return R.ok(m);
    }
}
