package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("level_tiers")
public class LevelTier {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("sort_order")
    private Integer sortOrder;
    private String label;
    @TableField("band_min")
    private Integer bandMin;
    @TableField("band_max")
    private Integer bandMax;
    private LocalDateTime createdAt;
}
