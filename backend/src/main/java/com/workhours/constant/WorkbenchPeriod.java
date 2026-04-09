package com.workhours.constant;

/** 工作台入账工时 / 完成任务的统计窗口 */
public enum WorkbenchPeriod {
    DAY,
    MONTH,
    QUARTER,
    YEAR,
    ALL;

    public static WorkbenchPeriod fromParam(String raw) {
        if (raw == null || raw.isBlank()) {
            return DAY;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return DAY;
        }
    }

    public String getLabel() {
        return switch (this) {
            case DAY -> "今日";
            case MONTH -> "本月";
            case QUARTER -> "本季度";
            case YEAR -> "本年";
            case ALL -> "累计";
        };
    }
}
