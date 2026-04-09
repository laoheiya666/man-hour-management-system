package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("users")
public class User {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String password;
    private String avatar;
    private String role;
    private Integer levelScore;
    /** 个人「工时简版 Excel」导出列（JSON 数组），为空则使用全站默认 */
    @TableField("work_hour_simple_export_columns")
    private String workHourSimpleExportColumns;
    /** 员工：导出 Excel（简版/完整版）是否附带顶部汇总区；null 视为开启 */
    @TableField("work_hour_export_summary")
    private Boolean workHourExportSummary;
    /** 任务列表页「仅看在办」筛选；员工「我的任务」与管理员「任务管理」共用 */
    @TableField("task_list_active_only")
    private Boolean taskListActiveOnly;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
