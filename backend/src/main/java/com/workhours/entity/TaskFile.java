package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("task_files")
public class TaskFile {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    /** 提交审核后关联到对应时间线事件；NULL 表示未提交的草稿附件 */
    @TableField("timeline_event_id")
    private Long timelineEventId;
    private String fileType;
    private String fileHash;
    private String objectKey;
    private String originalName;
    private Long fileSize;
    private LocalDateTime createdAt;
}
