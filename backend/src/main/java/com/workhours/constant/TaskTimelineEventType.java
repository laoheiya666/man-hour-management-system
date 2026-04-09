package com.workhours.constant;

public final class TaskTimelineEventType {
    private TaskTimelineEventType() {}

    /** 管理员创建任务并下发（待接受） */
    public static final String TASK_ASSIGNED = "TASK_ASSIGNED";
    /** 员工接受任务，进入进行中 */
    public static final String EMPLOYEE_ACCEPT = "EMPLOYEE_ACCEPT";
    /** 员工申请不接受任务（待管理员审批），可与「待接受」或「已打回」阶段发起 */
    public static final String EMPLOYEE_REJECT_ASSIGN = "EMPLOYEE_REJECT_ASSIGN";

    public static final String DELIVERY_SUBMIT = "DELIVERY_SUBMIT";
    public static final String ADMIN_SEND_BACK = "ADMIN_SEND_BACK";
    public static final String ADMIN_APPROVE = "ADMIN_APPROVE";
    public static final String EMPLOYEE_RESUME = "EMPLOYEE_RESUME";
    /** 管理员拒绝员工「不接受打回/安排」的申请后，任务继续按打回要求执行 */
    public static final String ADMIN_DENY_EMPLOYEE_REJECT = "ADMIN_DENY_EMPLOYEE_REJECT";
    /** 工时协商双方达成一致后写入任务时间线 */
    public static final String WORKHOUR_NEGOTIATION_SETTLED = "WORKHOUR_NEGOTIATION_SETTLED";
}
