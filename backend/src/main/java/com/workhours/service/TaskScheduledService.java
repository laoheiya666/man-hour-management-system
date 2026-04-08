package com.workhours.service;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 定时检查任务超时与截止提醒（约每分钟一次）。
 */
@Component
@RequiredArgsConstructor
public class TaskScheduledService {

    private final TaskService taskService;

    @Scheduled(fixedDelay = 60_000)
    public void runMaintenance() {
        taskService.runScheduledMaintenance();
    }
}
