package com.workhours.constant;

public final class TaskStatus {
    private TaskStatus() {}

    public static final String PENDING_ACCEPT = "PENDING_ACCEPT";
    public static final String REJECT_PENDING = "REJECT_PENDING";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String PENDING_REVIEW = "PENDING_REVIEW";
    public static final String SENT_BACK = "SENT_BACK";
    /** 截止时未提交且无在审延期，系统标记；不记工时 */
    public static final String EXPIRED = "EXPIRED";
    public static final String COMPLETED = "COMPLETED";
    public static final String CANCELLED = "CANCELLED";
}
