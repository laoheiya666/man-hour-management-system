package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("announcements")
public class Announcement {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private String content;
    @TableField("is_mandatory")
    private Boolean mandatory;
    /** 置顶（全站同时仅建议一条为 1；保存时自动取消其它公告置顶） */
    @TableField("is_pinned")
    private Boolean pinned;
    /** 公告等级/优先级，数值越大越靠前 */
    @TableField("sort_level")
    private Integer sortLevel;
    /** 必读时是否必须点「确认已读」才视为完成（否则计入浏览即视为已读） */
    @TableField("require_confirm")
    private Boolean requireConfirm;
    /** 附件 JSON 数组，元素含 name、objectKey、url、hash */
    @TableField("attachments_json")
    private String attachmentsJson;
    private LocalDateTime updateTime;
}
