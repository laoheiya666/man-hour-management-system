package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("work_hour_adjustments")
public class WorkHourAdjustment {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long taskId;
    private Long userId;
    private BigDecimal oldHours;
    private BigDecimal newHours;
    private String reason;
    /** 申请说明富文本 HTML（可与 reason 同时存在；列表摘要仍可用纯文本 reason） */
    @TableField("reason_html")
    private String reasonHtml;
    /** JSON 数组：[{url,originalName?,objectKey?}]，双方可见 */
    @TableField("attachments_json")
    private String attachmentsJson;
    private String status;
    /** ADMIN：管理员直接发起待员工确认；EMPLOYEE：员工发起待管理员审批 */
    private String initiator;
    private Long adminApproverId;
    private Long createdBy;
    private LocalDateTime createdAt;
    private LocalDateTime respondedAt;

    /** 员工拒绝管理员发起的调整时填写的摘要 */
    @TableField("respond_reject_reason")
    private String respondRejectReason;
    /** 员工拒绝原因富文本，管理员等可在详情查看 */
    @TableField("respond_reject_reason_html")
    private String respondRejectReasonHtml;
    /** 管理员驳回员工申请时填写的摘要 */
    @TableField("admin_decline_reason")
    private String adminDeclineReason;
    /** 管理员驳回原因富文本 */
    @TableField("admin_decline_reason_html")
    private String adminDeclineReasonHtml;
}
