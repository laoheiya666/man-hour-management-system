package com.workhours.dto;

import lombok.Data;

/** 公告附件：与 /api/files/upload 返回字段对应，存入 announcements.attachments_json */
@Data
public class AnnouncementAttachmentPayload {
    private String name;
    private String objectKey;
    /** 上传接口返回的可访问 URL（兼容相对路径） */
    private String url;
    private String hash;
}
