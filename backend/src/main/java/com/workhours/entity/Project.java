package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@TableName("projects")
public class Project {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private String content;
    @TableField("level_limit")
    private Integer levelLimit;
    private String category;
    @TableField("category_id")
    private Long categoryId;
    /** 管理员勾选「无附件」时 true，用于向员工说明并非漏传 */
    @TableField("no_files_confirmed")
    private Boolean noFilesConfirmed;
    @TableField("std_work_hour")
    private BigDecimal stdWorkHour;
    @TableField("created_by")
    private Long createdBy;
    private LocalDateTime createdAt;
    /** 由数据库 ON UPDATE 维护；写入时不覆盖为 null */
    @TableField(value = "updated_at", updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updatedAt;

    public Long getId() {
        return id;
    }

    public void setId(Long value) {
        this.id = value;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String value) {
        this.title = value;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String value) {
        this.content = value;
    }

    public Integer getLevelLimit() {
        return levelLimit;
    }

    public void setLevelLimit(Integer value) {
        this.levelLimit = value;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String value) {
        this.category = value;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long value) {
        this.categoryId = value;
    }

    public Boolean getNoFilesConfirmed() {
        return noFilesConfirmed;
    }

    public void setNoFilesConfirmed(Boolean value) {
        this.noFilesConfirmed = value;
    }

    public BigDecimal getStdWorkHour() {
        return stdWorkHour;
    }

    public void setStdWorkHour(BigDecimal value) {
        this.stdWorkHour = value;
    }

    public Long getCreatedBy() {
        return createdBy;
    }

    public void setCreatedBy(Long value) {
        this.createdBy = value;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime value) {
        this.createdAt = value;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime value) {
        this.updatedAt = value;
    }
}