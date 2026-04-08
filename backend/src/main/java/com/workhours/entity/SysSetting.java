package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 系统可配置项（键值），管理员在「系统设置」中维护。
 */
@Data
@TableName("sys_settings")
public class SysSetting {
    @TableId(value = "setting_key", type = IdType.INPUT)
    private String settingKey;
    @TableField("setting_value")
    private String settingValue;
    private LocalDateTime updatedAt;
}
