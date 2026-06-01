package com.workhours.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 打回前任务状态，序列化存入 tasks.send_back_undo_snapshot */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class SendBackUndoSnapshot {
    private String previousStatus;
    private LocalDateTime submitDeadline;
    private LocalDateTime reworkDeadline;
    private LocalDateTime startTime;
    private LocalDateTime endTime;
    private Integer reworkRound;
    private String rejectReason;
    private String deliveryContent;
    private Integer pendingDelayMinutes;
    private BigDecimal pendingLogHours;
    private Boolean negotiationReopenBookPending;
    private Boolean pendingReapproveReuseWorklog;
    private Boolean deadlineRemindSent;
    private RevokedWorkLogPayload revokedWorkLog;
    private boolean scoreWasDeducted;

    @Data
    public static class RevokedWorkLogPayload {
        private Long userId;
        private BigDecimal actualHours;
        private Boolean isRework;
        private String remark;
        private LocalDateTime createdAt;
    }
}
