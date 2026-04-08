package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("comments")
public class Comment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long postId;
    /** 追评：所回复的评论 id，顶层为空 */
    private Long parentId;
    private Long userId;
    private String content;
    private LocalDateTime createdAt;
}
