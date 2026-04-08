package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("work_hour_adjustments")
public class WorkHourAdjustment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    private Long userId;
    private BigDecimal oldHours;
    private BigDecimal newHours;
    private String reason;
    private String status;
    /** ADMIN：管理员直接发起待员工确认；EMPLOYEE：员工发起待管理员审批 */
    private String initiator;
    private Long adminApproverId;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime respondedAt;
}
