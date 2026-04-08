package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_timeline_events")
public class TaskTimelineEvent {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    /** DELIVERY_SUBMIT | ADMIN_SEND_BACK | ADMIN_APPROVE | EMPLOYEE_RESUME */
    private String eventType;
    @TableField("content_html")
    private String contentHtml;
    /** 事件发生时的返工轮次快照（提交/打回后可能已变，仅作展示） */
    private Integer reworkRound;
    private LocalDateTime createdAt;
}
