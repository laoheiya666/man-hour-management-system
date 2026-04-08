package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("project_categories")
public class ProjectCategory {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String name;
    private BigDecimal defaultStdHours;
    private Integer sortOrder;
    @TableField("is_other")
    private Boolean isOther;
    private LocalDateTime createdAt;
}
