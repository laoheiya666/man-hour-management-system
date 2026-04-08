package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("file_storage_dedup")
public class FileStorageDedup {
    @TableId
    private String fileHash;
    private String objectKey;
    private String contentType;
    private LocalDateTime createdAt;
}
