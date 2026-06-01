package com.workhours.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("tasks")
public class Task {
    @TableId(type = IdType.AUTO)
    private Long id;
    private String title;
    private Long projectId;
    private Long userId;
    private String status;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private LocalDateTime submitDeadline;
    private String rejectReason;
    private Integer delayCount;
    /** 员工发起「不接受任务」驳回次数 */
    private Integer rejectApplyCount;
    /** 管理员打回返工轮次，>0 时审核通过记为返工工时 */
    private Integer reworkRound;
    private LocalDateTime reworkDeadline;
    /** 管理员将任务指派给当前负责人的时间（改派时更新） */
    @TableField("assigned_at")
    private LocalDateTime assignedAt;
    /** 分配任务时从项目复制的标准工时，避免日后改项目导致历史任务显示不一致 */
    @TableField("std_work_hour_snapshot")
    private BigDecimal stdWorkHourSnapshot;
    /** 员工申请延长截止的分钟数，非空表示待管理员审批；清空待审须写 NULL，故更新时始终带上该字段 */
    @TableField(value = "pending_delay_minutes", updateStrategy = FieldStrategy.ALWAYS)
    private Integer pendingDelayMinutes;
    /** 员工提交审核时填写的交付说明（富文本 HTML） */
    @TableField("delivery_content")
    private String deliveryContent;
    /** 距截止 15 分钟内提醒是否已发送（员工+管理员各发一条） */
    @TableField("deadline_remind_sent")
    private Boolean deadlineRemindSent;
    /** 管理员打回时可选：下次审核通过按此工时入账（非空则优先于起止时间推算） */
    @TableField("pending_log_hours")
    private BigDecimal pendingLogHours;
    /**
     * 因「已完成任务 + 工时协商」重新打开后，下一次审核通过时应更新（而非新增）最后一条完工工时记录。
     */
    @TableField("negotiation_reopen_book_pending")
    private Boolean negotiationReopenBookPending;
    /**
     * 已完成任务打回时勾选「保留原入账」：下次审核通过不新增 work_log、不改 created_at，且不重复加等级分。
     */
    @TableField("pending_reapprove_reuse_worklog")
    private Boolean pendingReapproveReuseWorklog;
    /** 最近一次打回前状态 JSON；员工「继续返工」时清空，管理员从驳回审批同意恢复时清除；已打回下员工申请不接受时仍保留 */
    @TableField(value = "send_back_undo_snapshot", updateStrategy = FieldStrategy.ALWAYS)
    private String sendBackUndoSnapshot;
    /** 管理员最近一次打回说明富文本，与「员工在已打回下申请不接受」的说明分离，便于按原/新理由再约束 */
    @TableField("last_admin_send_back_content")
    private String lastAdminSendBackContent;
    /** 待接受时管理员直撤为已取消，可选备注（列表展示，不入时间线） */
    @TableField("admin_direct_cancel_remark")
    private String adminDirectCancelRemark;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
