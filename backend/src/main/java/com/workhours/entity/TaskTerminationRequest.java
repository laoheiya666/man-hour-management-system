package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 已接收后管理员申请撤销/删除；物理删除任务后本行仍保留作审计。 */
@Data
@TableName("task_termination_requests")
public class TaskTerminationRequest {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    private String kind;
    private String status;
    private Long adminId;
    private String adminReason;
    private Long assigneeId;
    private String assigneeResponseReason;
    private String taskTitleSnapshot;
    private Long projectIdSnapshot;
    private String projectTitleSnapshot;
    private LocalDateTime createdAt;
    private LocalDateTime resolvedAt;
    private LocalDateTime taskDeletedAt;
}
