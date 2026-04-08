package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("post_files")
public class PostFile {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long postId;
    private String fileType;
    private String fileHash;
    private String objectKey;
    private String originalName;
    private Long fileSize;
    private LocalDateTime createdAt;
}
