package com.workhours.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import com.workhours.constant.TaskTimelineEventType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 与 {@link DatabaseColumnMigration} 大迁移解耦、优先执行：将 {@code task_timeline_events.event_type} 扩为
 * {@link TaskTimelineEventType#EVENT_TYPE_DB_MAX_LEN}，避免前面迁移阶段抛错时整段未跑完、列仍为 VARCHAR(32) 导致插入失败。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TaskTimelineEventTypeColumnFix implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(TaskTimelineEventTypeColumnFix.class);

    private final JdbcTemplate jdbcTemplate;

    public TaskTimelineEventTypeColumnFix(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            if (!tableExists("task_timeline_events")) {
                return;
            }
            Integer maxLen = jdbcTemplate.queryForObject(
                    """
                            SELECT CHARACTER_MAXIMUM_LENGTH FROM information_schema.COLUMNS
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'task_timeline_events' AND COLUMN_NAME = 'event_type'
                            """,
                    Integer.class);
            if (maxLen == null) {
                return;
            }
            if (maxLen >= TaskTimelineEventType.EVENT_TYPE_DB_MAX_LEN) {
                return;
            }
            jdbcTemplate.execute(
                    "ALTER TABLE task_timeline_events MODIFY COLUMN event_type VARCHAR("
                            + TaskTimelineEventType.EVENT_TYPE_DB_MAX_LEN
                            + ") NOT NULL COMMENT 'TaskTimelineEventType 等'");
            log.info(
                    "已优先扩展 task_timeline_events.event_type 为 VARCHAR({})（原长度: {}）",
                    TaskTimelineEventType.EVENT_TYPE_DB_MAX_LEN,
                    maxLen);
        } catch (Exception e) {
            log.error("扩展 task_timeline_events.event_type 失败，时间线插入仍可能因列过短而失败: {}", e.getMessage());
        }
    }

    private boolean tableExists(String name) {
        try {
            Integer c =
                    jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?",
                            Integer.class,
                            name);
            return c != null && c > 0;
        } catch (Exception e) {
            return false;
        }
    }
}
