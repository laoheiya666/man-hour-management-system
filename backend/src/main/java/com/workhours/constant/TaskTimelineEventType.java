package com.workhours.constant;

public final class TaskTimelineEventType {
    private TaskTimelineEventType() {}

    /** 与表 {@code task_timeline_events.event_type} 设计长度一致；旧库可能曾为 VARCHAR(32)。 */
    public static final int EVENT_TYPE_DB_MAX_LEN = 128;

    /** 管理员创建任务并下发（待接受） */
    public static final String TASK_ASSIGNED = "TASK_ASSIGNED";
    /** 员工接受任务，进入进行中 */
    public static final String EMPLOYEE_ACCEPT = "EMPLOYEE_ACCEPT";
    /** 员工申请不接受任务（待管理员审批），可与「待接受」或「已打回」阶段发起 */
    public static final String EMPLOYEE_REJECT_ASSIGN = "EMPLOYEE_REJECT_ASSIGN";

    public static final String DELIVERY_SUBMIT = "DELIVERY_SUBMIT";
    public static final String ADMIN_SEND_BACK = "ADMIN_SEND_BACK";
    /** 管理员撤销最近一次打回，任务恢复至打回前状态 */
    public static final String ADMIN_UNDO_SEND_BACK = "ADMIN_UNDO_SEND_BACK";
    public static final String ADMIN_APPROVE = "ADMIN_APPROVE";
    public static final String EMPLOYEE_RESUME = "EMPLOYEE_RESUME";
    /** 管理员拒绝员工「不接受打回/安排」的申请后，任务继续按打回要求执行 */
    public static final String ADMIN_DENY_EMPLOYEE_REJECT = "ADMIN_DENY_EMPLOYEE_REJECT";
    /**
     * 管理员同意员工对「已打回」的不接受申请，任务恢复至该次打回前状态。
     * 存库值须 ≤32 字符以兼容历史 {@code VARCHAR(32)} 表；旧版超长枚举已映射为短串。
     */
    public static final String ADMIN_AGREE_EMPLOYEE_REFUSE_REWORK = "ADMIN_AGREE_REFUSE_REWORK";
    /** 工时协商双方达成一致后写入任务时间线 */
    public static final String WORKHOUR_NEGOTIATION_SETTLED = "WORKHOUR_NEGOTIATION_SETTLED";
    /** 已接收后管理员申请撤销或删除，待负责人审批 */
    public static final String ADMIN_TERMINATION_REQUEST = "ADMIN_TERMINATION_REQUEST";
    /** 负责人对撤销/删除申请同意或拒绝 */
    public static final String EMPLOYEE_TERMINATION_DECISION = "EMPLOYEE_TERMINATION_DECISION";
}
