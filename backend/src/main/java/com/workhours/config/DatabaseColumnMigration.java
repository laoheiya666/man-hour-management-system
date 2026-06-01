package com.workhours.config;

import com.workhours.constant.TaskTimelineEventType;
import com.workhours.service.TaskService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 为已存在库补充 tasks 表字段（新装库由 bootstrap.sql 已含列）。
 */
@Component
@Order(0)
@ConditionalOnProperty(prefix = "app.init", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DatabaseColumnMigration implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DatabaseColumnMigration.class);

    private final JdbcTemplate jdbcTemplate;
    private final TaskService taskService;

    public DatabaseColumnMigration(JdbcTemplate jdbcTemplate, @Lazy TaskService taskService) {
        this.jdbcTemplate = jdbcTemplate;
        this.taskService = taskService;
    }

    @Override
    public void run(String... args) {
        try {
            if (!tableExists("users")) {
                return;
            }
            addColumnIfMissing("users", "updated_at",
                    "ALTER TABLE users ADD COLUMN updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP");
            addColumnIfMissing("users", "work_hour_simple_export_columns",
                    "ALTER TABLE users ADD COLUMN work_hour_simple_export_columns TEXT DEFAULT NULL COMMENT '个人简版工时导出列JSON，空=用全站默认'");
            addColumnIfMissing("users", "work_hour_export_summary",
                    "ALTER TABLE users ADD COLUMN work_hour_export_summary TINYINT(1) NOT NULL DEFAULT 1 COMMENT '员工：工时导出是否附带Excel汇总'");
            addColumnIfMissing("users", "task_list_active_only",
                    "ALTER TABLE users ADD COLUMN task_list_active_only TINYINT(1) NOT NULL DEFAULT 0 COMMENT '任务列表仅看在办偏好'");
            addColumnIfMissing("users", "display_name",
                    "ALTER TABLE users ADD COLUMN display_name VARCHAR(128) DEFAULT NULL COMMENT '显示名称，空则界面用 username'");
            ensureUsersDisplayNameUniqueIndex();
            addColumnIfMissing("users", "banned_until",
                    "ALTER TABLE users ADD COLUMN banned_until DATETIME DEFAULT NULL COMMENT '封禁截止时间，NULL=未封禁'");
            ensureProjectCategoriesTable();
            ensureProjectFilesTable();
            ensureLevelTiersTable();
            ensureSysSettingsTable();
            addColumnIfMissing("projects", "category_id",
                    "ALTER TABLE projects ADD COLUMN category_id BIGINT DEFAULT NULL");
            addColumnIfMissing("projects", "no_files_confirmed",
                    "ALTER TABLE projects ADD COLUMN no_files_confirmed TINYINT(1) NOT NULL DEFAULT 0 COMMENT '管理员确认无附件'");
            addColumnIfMissing("projects", "updated_at",
                    "ALTER TABLE projects ADD COLUMN updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP");
            addColumnIfMissing("projects", "last_completed_work_hours",
                    "ALTER TABLE projects ADD COLUMN last_completed_work_hours DECIMAL(10,2) DEFAULT NULL COMMENT '项目下最近一次完工入账工时'");
            addColumnIfMissing("tasks", "reject_apply_count",
                    "ALTER TABLE tasks ADD COLUMN reject_apply_count INT NOT NULL DEFAULT 0 COMMENT '员工申请驳回次数'");
            addColumnIfMissing("tasks", "rework_round",
                    "ALTER TABLE tasks ADD COLUMN rework_round INT NOT NULL DEFAULT 0 COMMENT '打回返工轮次'");
            addColumnIfMissing("tasks", "std_work_hour_snapshot",
                    "ALTER TABLE tasks ADD COLUMN std_work_hour_snapshot DECIMAL(10,2) DEFAULT NULL COMMENT '分配时锁定的项目标准工时'");
            addColumnIfMissing("tasks", "pending_delay_minutes",
                    "ALTER TABLE tasks ADD COLUMN pending_delay_minutes INT NULL COMMENT '员工申请延期，待管理员审核；0 表示未指定时长'");
            addColumnIfMissing("tasks", "delivery_content",
                    "ALTER TABLE tasks ADD COLUMN delivery_content MEDIUMTEXT NULL COMMENT '员工提交审核时的交付富文本 HTML'");
            addColumnIfMissing("tasks", "deadline_remind_sent",
                    "ALTER TABLE tasks ADD COLUMN deadline_remind_sent TINYINT(1) NOT NULL DEFAULT 0 COMMENT '截止前15分钟提醒是否已发'");
            addColumnIfMissing("tasks", "pending_log_hours",
                    "ALTER TABLE tasks ADD COLUMN pending_log_hours DECIMAL(10,2) DEFAULT NULL COMMENT '打回时可指定：下次审核通过时按此工时计入'");
            addColumnIfMissing("tasks", "assigned_at",
                    "ALTER TABLE tasks ADD COLUMN assigned_at DATETIME DEFAULT NULL COMMENT '任务下发/改派给当前负责人的时间'");
            addColumnIfMissing("tasks", "negotiation_reopen_book_pending",
                    "ALTER TABLE tasks ADD COLUMN negotiation_reopen_book_pending TINYINT(1) NOT NULL DEFAULT 0 COMMENT '协商重开：下次审核通过时更新原完工工时记录'");
            addColumnIfMissing("tasks", "pending_reapprove_reuse_worklog",
                    "ALTER TABLE tasks ADD COLUMN pending_reapprove_reuse_worklog TINYINT(1) NOT NULL DEFAULT 0 COMMENT '保留原入账打回：下次审核通过复用原 work_log'");
            addColumnIfMissing("tasks", "send_back_undo_snapshot",
                    "ALTER TABLE tasks ADD COLUMN send_back_undo_snapshot MEDIUMTEXT DEFAULT NULL COMMENT '打回前任务状态JSON，用于撤销打回'");
            addColumnIfMissing("tasks", "last_admin_send_back_content",
                    "ALTER TABLE tasks ADD COLUMN last_admin_send_back_content MEDIUMTEXT DEFAULT NULL COMMENT '管理员最近一次打回说明'");
            addColumnIfMissing("tasks", "admin_direct_cancel_remark",
                    "ALTER TABLE tasks ADD COLUMN admin_direct_cancel_remark MEDIUMTEXT DEFAULT NULL COMMENT '待接受阶段管理员直撤备注'");
            ensureTaskTerminationRequestsTable();
            backfillTaskAssignedAt();
            addColumnIfMissing("announcements", "is_pinned",
                    "ALTER TABLE announcements ADD COLUMN is_pinned TINYINT(1) NOT NULL DEFAULT 0");
            addColumnIfMissing("announcements", "sort_level",
                    "ALTER TABLE announcements ADD COLUMN sort_level INT NOT NULL DEFAULT 0");
            addColumnIfMissing("announcements", "require_confirm",
                    "ALTER TABLE announcements ADD COLUMN require_confirm TINYINT(1) NOT NULL DEFAULT 1");
            addColumnIfMissing("announcements", "attachments_json",
                    "ALTER TABLE announcements ADD COLUMN attachments_json TEXT DEFAULT NULL COMMENT '公告附件JSON'");
            addColumnIfMissing("work_hour_adjustments", "initiator",
                    "ALTER TABLE work_hour_adjustments ADD COLUMN initiator VARCHAR(16) NOT NULL DEFAULT 'ADMIN' COMMENT 'ADMIN, EMPLOYEE'");
            addColumnIfMissing("work_hour_adjustments", "admin_approver_id",
                    "ALTER TABLE work_hour_adjustments ADD COLUMN admin_approver_id BIGINT DEFAULT NULL");
            addColumnIfMissing("work_hour_adjustments", "reason_html",
                    "ALTER TABLE work_hour_adjustments ADD COLUMN reason_html MEDIUMTEXT DEFAULT NULL COMMENT '申请说明富文本'");
            addColumnIfMissing("work_hour_adjustments", "attachments_json",
                    "ALTER TABLE work_hour_adjustments ADD COLUMN attachments_json TEXT DEFAULT NULL COMMENT '附件JSON'");
            addColumnIfMissing("work_hour_adjustments", "respond_reject_reason",
                    "ALTER TABLE work_hour_adjustments ADD COLUMN respond_reject_reason VARCHAR(512) DEFAULT NULL COMMENT '员工拒绝调整说明摘要'");
            addColumnIfMissing("work_hour_adjustments", "respond_reject_reason_html",
                    "ALTER TABLE work_hour_adjustments ADD COLUMN respond_reject_reason_html MEDIUMTEXT DEFAULT NULL COMMENT '员工拒绝原因富文本'");
            addColumnIfMissing("work_hour_adjustments", "admin_decline_reason",
                    "ALTER TABLE work_hour_adjustments ADD COLUMN admin_decline_reason VARCHAR(512) DEFAULT NULL COMMENT '管理员驳回员工申请说明摘要'");
            addColumnIfMissing("work_hour_adjustments", "admin_decline_reason_html",
                    "ALTER TABLE work_hour_adjustments ADD COLUMN admin_decline_reason_html MEDIUMTEXT DEFAULT NULL COMMENT '管理员驳回原因富文本'");
            addColumnIfMissing("user_announcement_reads", "view_count",
                    "ALTER TABLE user_announcement_reads ADD COLUMN view_count INT NOT NULL DEFAULT 0");
            addColumnIfMissing("user_announcement_reads", "last_view_at",
                    "ALTER TABLE user_announcement_reads ADD COLUMN last_view_at DATETIME DEFAULT NULL");
            addColumnIfMissing("user_announcement_reads", "confirmed_at",
                    "ALTER TABLE user_announcement_reads ADD COLUMN confirmed_at DATETIME DEFAULT NULL");
            addColumnIfMissing("comments", "parent_id",
                    "ALTER TABLE comments ADD COLUMN parent_id BIGINT DEFAULT NULL");
            widenCommentsContentToMediumtext();
            widenPostsContentToLongtext();
            ensurePostViewsTable();
            ensurePostFilesTable();
            ensurePostFavoritesTable();
            ensureTaskTimelineEventsTable();
            widenTaskTimelineEventTypeColumn();
            addColumnIfMissing("task_files", "timeline_event_id",
                    "ALTER TABLE task_files ADD COLUMN timeline_event_id BIGINT DEFAULT NULL COMMENT '关联时间线事件，NULL=草稿'");
            ensureTaskFilesTimelineIndexAndFk();
            repairUnderbookedAutoApprovalWorkLogs();
        } catch (Exception e) {
            log.warn("列增量迁移跳过或失败（可忽略若已最新）: {}", e.getMessage());
        }
    }

    /**
     * 旧版审核通过优先按起止时间折算入账，可能少于分配/项目标准工时。
     * 对系统生成的「审核通过」类记录且实际入账低于合同工时的行，对齐为快照或项目标准，并刷新项目 last_completed_work_hours。
     * 幂等：对齐后与合同相等，不再命中条件。
     */
    private void repairUnderbookedAutoApprovalWorkLogs() {
        try {
            if (!tableExists("work_logs") || !tableExists("tasks") || !tableExists("projects")) {
                return;
            }
            boolean hasAdj = tableExists("work_hour_adjustments");
            String noConfirmedAdj =
                    hasAdj
                            ? """
                              AND NOT EXISTS (
                                SELECT 1 FROM work_hour_adjustments wha
                                WHERE wha.task_id = t.id AND wha.status = 'CONFIRMED'
                              )
                              """
                            : "";
            String selectPids =
                    """
                            SELECT DISTINCT t.project_id FROM work_logs wl
                            INNER JOIN tasks t ON t.id = wl.task_id AND t.status = 'COMPLETED'
                            INNER JOIN projects p ON p.id = t.project_id
                            WHERE (wl.remark = '审核通过' OR wl.remark = '审核通过（返工段）')
                              AND COALESCE(NULLIF(t.std_work_hour_snapshot, 0), NULLIF(p.std_work_hour, 0)) IS NOT NULL
                              AND wl.actual_hours IS NOT NULL
                              AND wl.actual_hours < COALESCE(NULLIF(t.std_work_hour_snapshot, 0), NULLIF(p.std_work_hour, 0))
                            """
                            + noConfirmedAdj;
            List<Long> projectIds = jdbcTemplate.queryForList(selectPids, Long.class);
            if (projectIds == null || projectIds.isEmpty()) {
                return;
            }
            Set<Long> uniqueProjectIds = new LinkedHashSet<>(projectIds);
            String updateLogs =
                    """
                            UPDATE work_logs wl
                            INNER JOIN tasks t ON t.id = wl.task_id AND t.status = 'COMPLETED'
                            INNER JOIN projects p ON p.id = t.project_id
                            SET wl.actual_hours = COALESCE(NULLIF(t.std_work_hour_snapshot, 0), NULLIF(p.std_work_hour, 0))
                            WHERE (wl.remark = '审核通过' OR wl.remark = '审核通过（返工段）')
                              AND COALESCE(NULLIF(t.std_work_hour_snapshot, 0), NULLIF(p.std_work_hour, 0)) IS NOT NULL
                              AND wl.actual_hours IS NOT NULL
                              AND wl.actual_hours < COALESCE(NULLIF(t.std_work_hour_snapshot, 0), NULLIF(p.std_work_hour, 0))
                            """
                            + noConfirmedAdj;
            int updated = jdbcTemplate.update(updateLogs);
            if (updated > 0) {
                for (Long pid : uniqueProjectIds) {
                    if (pid != null) {
                        taskService.refreshProjectLastCompletedWorkHours(pid);
                    }
                }
                log.info("已修复偏低的审核入账工时 {} 条，并刷新 {} 个项目 last_completed_work_hours", updated, uniqueProjectIds.size());
            }
        } catch (Exception e) {
            log.warn("修复历史入账工时跳过: {}", e.getMessage());
        }
    }

    private void ensureProjectCategoriesTable() {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'project_categories'",
                Integer.class);
        if (n != null && n > 0) {
            return;
        }
        jdbcTemplate.execute("""
                CREATE TABLE project_categories (
                  id BIGINT PRIMARY KEY AUTO_INCREMENT,
                  name VARCHAR(128) NOT NULL UNIQUE,
                  default_std_hours DECIMAL(10,2) NOT NULL DEFAULT 0,
                  sort_order INT NOT NULL DEFAULT 0,
                  is_other TINYINT(1) NOT NULL DEFAULT 0,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
        log.info("已创建表 project_categories");
    }

    private void ensureProjectFilesTable() {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'project_files'",
                Integer.class);
        if (n != null && n > 0) {
            return;
        }
        jdbcTemplate.execute("""
                CREATE TABLE project_files (
                  id BIGINT PRIMARY KEY AUTO_INCREMENT,
                  project_id BIGINT NOT NULL,
                  file_hash VARCHAR(128) NOT NULL,
                  object_key VARCHAR(512) NOT NULL,
                  original_name VARCHAR(512) DEFAULT NULL,
                  file_size BIGINT DEFAULT 0,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  KEY idx_pfile_proj (project_id),
                  CONSTRAINT fk_pfile_proj FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
        log.info("已创建表 project_files");
    }

    private void ensureLevelTiersTable() {
        if (!tableExists("level_tiers")) {
            jdbcTemplate.execute("""
                    CREATE TABLE level_tiers (
                      id BIGINT PRIMARY KEY AUTO_INCREMENT,
                      sort_order INT NOT NULL DEFAULT 0,
                      label VARCHAR(64) NOT NULL COMMENT '头衔名称',
                      band_min INT NOT NULL COMMENT '用户分数区间下限（含），项目选项对应此值',
                      band_max INT NOT NULL COMMENT '用户分数区间上限（含）',
                      created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                      KEY idx_level_tiers_sort (sort_order)
                    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                    """);
            log.info("已创建表 level_tiers");
        }
        Integer cnt = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM level_tiers", Integer.class);
        if (cnt != null && cnt == 0) {
            jdbcTemplate.update(
                    "INSERT INTO level_tiers (sort_order, label, band_min, band_max) VALUES (0,'初级',0,9),(1,'中级',10,29),(2,'高级',30,59),(3,'资深',60,100)");
            log.info("已写入默认等级档数据");
        }
    }

    private void ensureSysSettingsTable() {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = 'sys_settings'",
                Integer.class);
        if (n != null && n > 0) {
            return;
        }
        jdbcTemplate.execute("""
                CREATE TABLE sys_settings (
                  setting_key VARCHAR(128) PRIMARY KEY,
                  setting_value TEXT,
                  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
        log.info("已创建表 sys_settings");
        jdbcTemplate.update(
                "INSERT INTO sys_settings (setting_key, setting_value) VALUES ('task.defaultSubmitDeadlineTime', '18:00:00')");
    }

    private void ensurePostViewsTable() {
        if (tableExists("post_views")) {
            return;
        }
        jdbcTemplate.execute("""
                CREATE TABLE post_views (
                  user_id BIGINT NOT NULL,
                  post_id BIGINT NOT NULL,
                  view_count INT NOT NULL DEFAULT 0,
                  last_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                  PRIMARY KEY (user_id, post_id),
                  KEY idx_pv_post (post_id),
                  CONSTRAINT fk_pv_user FOREIGN KEY (user_id) REFERENCES users(id),
                  CONSTRAINT fk_pv_post FOREIGN KEY (post_id) REFERENCES posts(id) ON DELETE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
        log.info("已创建表 post_views");
    }

    private void ensureTaskTimelineEventsTable() {
        if (tableExists("task_timeline_events")) {
            return;
        }
        jdbcTemplate.execute("""
                CREATE TABLE task_timeline_events (
                  id BIGINT PRIMARY KEY AUTO_INCREMENT,
                  task_id BIGINT NOT NULL,
                  event_type VARCHAR(128) NOT NULL,
                  content_html MEDIUMTEXT,
                  rework_round INT DEFAULT NULL,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  KEY idx_tte_task (task_id),
                  CONSTRAINT fk_tte_task FOREIGN KEY (task_id) REFERENCES tasks(id) ON DELETE CASCADE
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
        log.info("已创建表 task_timeline_events");
    }

    /** 旧库 event_type 为 VARCHAR(32)，部分枚举常量变长后超长；与 {@link TaskTimelineEventTypeColumnFix} 对齐扩至 128。 */
    private void widenTaskTimelineEventTypeColumn() {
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
            int len = TaskTimelineEventType.EVENT_TYPE_DB_MAX_LEN;
            jdbcTemplate.execute(
                    "ALTER TABLE task_timeline_events MODIFY COLUMN event_type VARCHAR("
                            + len
                            + ") NOT NULL COMMENT 'TaskTimelineEventType 等'");
            log.info("已扩展 task_timeline_events.event_type 为 VARCHAR({})（原长度: {}）", len, maxLen);
        } catch (Exception e) {
            log.warn("扩展 task_timeline_events.event_type 跳过: {}", e.getMessage());
        }
    }

    private void ensureTaskTerminationRequestsTable() {
        if (tableExists("task_termination_requests")) {
            return;
        }
        jdbcTemplate.execute("""
                CREATE TABLE task_termination_requests (
                  id BIGINT PRIMARY KEY AUTO_INCREMENT,
                  task_id BIGINT NOT NULL,
                  kind VARCHAR(16) NOT NULL COMMENT 'WITHDRAW, DELETE',
                  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING, APPROVED, REJECTED',
                  admin_id BIGINT NOT NULL,
                  admin_reason MEDIUMTEXT NOT NULL,
                  assignee_id BIGINT NOT NULL,
                  assignee_response_reason MEDIUMTEXT DEFAULT NULL,
                  task_title_snapshot VARCHAR(255) DEFAULT NULL,
                  project_id_snapshot BIGINT DEFAULT NULL,
                  project_title_snapshot VARCHAR(255) DEFAULT NULL,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  resolved_at DATETIME DEFAULT NULL,
                  task_deleted_at DATETIME DEFAULT NULL,
                  KEY idx_ttr_task (task_id),
                  KEY idx_ttr_status (status)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
        log.info("已创建表 task_termination_requests");
    }

    private void ensurePostFilesTable() {
        if (tableExists("post_files")) {
            return;
        }
        jdbcTemplate.execute("""
                CREATE TABLE post_files (
                  id BIGINT PRIMARY KEY AUTO_INCREMENT,
                  post_id BIGINT NOT NULL,
                  file_type VARCHAR(16) NOT NULL COMMENT 'FILE, VIDEO',
                  file_hash VARCHAR(128) NOT NULL,
                  object_key VARCHAR(512) NOT NULL,
                  original_name VARCHAR(512) DEFAULT NULL,
                  file_size BIGINT DEFAULT 0,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  CONSTRAINT fk_pf_post FOREIGN KEY (post_id) REFERENCES posts(id) ON DELETE CASCADE,
                  KEY idx_pf_post (post_id),
                  KEY idx_pf_hash (file_hash)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
        log.info("已创建表 post_files");
    }

    private void ensurePostFavoritesTable() {
        if (tableExists("post_favorites")) {
            return;
        }
        jdbcTemplate.execute("""
                CREATE TABLE post_favorites (
                  post_id BIGINT NOT NULL,
                  user_id BIGINT NOT NULL,
                  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                  PRIMARY KEY (post_id, user_id),
                  CONSTRAINT fk_pfav_post FOREIGN KEY (post_id) REFERENCES posts(id) ON DELETE CASCADE,
                  CONSTRAINT fk_pfav_user FOREIGN KEY (user_id) REFERENCES users(id)
                ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci
                """);
        log.info("已创建表 post_favorites");
    }

    /** 非空 display_name 与 username 共用全局唯一；若库中已有重复则跳过建索引，由应用层校验。 */
    private void ensureUsersDisplayNameUniqueIndex() {
        try {
            if (!tableExists("users")) {
                return;
            }
            Integer n = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'users' AND index_name = 'uk_users_display_name'",
                    Integer.class);
            if (n != null && n > 0) {
                return;
            }
            jdbcTemplate.execute("ALTER TABLE users ADD UNIQUE KEY uk_users_display_name (display_name)");
            log.info("已添加索引 users.uk_users_display_name");
        } catch (Exception e) {
            log.warn("添加 users.display_name 唯一索引跳过（若存在重复数据需先清理）: {}", e.getMessage());
        }
    }

    private boolean tableExists(String table) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() AND table_name = ?",
                Integer.class, table);
        return n != null && n > 0;
    }

    private void addColumnIfMissing(String table, String column, String alterSql) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = ? AND column_name = ?",
                Integer.class, table, column);
        if (n != null && n == 0) {
            jdbcTemplate.execute(alterSql);
            log.info("已添加列 {}.{}", table, column);
        }
    }

    private void ensureTaskFilesTimelineIndexAndFk() {
        if (!tableExists("task_files") || !tableExists("task_timeline_events")) {
            return;
        }
        Integer idx = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema = DATABASE() AND table_name = 'task_files' AND index_name = 'idx_tf_timeline'",
                Integer.class);
        if (idx != null && idx == 0) {
            jdbcTemplate.execute("ALTER TABLE task_files ADD KEY idx_tf_timeline (timeline_event_id)");
            log.info("已添加索引 task_files.idx_tf_timeline");
        }
        Integer fk = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.table_constraints WHERE table_schema = DATABASE() AND table_name = 'task_files' AND constraint_name = 'fk_tf_tte'",
                Integer.class);
        if (fk != null && fk == 0) {
            try {
                jdbcTemplate.execute(
                        "ALTER TABLE task_files ADD CONSTRAINT fk_tf_tte FOREIGN KEY (timeline_event_id) REFERENCES task_timeline_events(id) ON DELETE SET NULL");
                log.info("已添加外键 task_files.fk_tf_tte");
            } catch (Exception e) {
                log.warn("添加 task_files.fk_tf_tte 失败（可忽略若已存在）: {}", e.getMessage());
            }
        }
    }

    /** 将 assigned_at 对齐为真实下发时间：优先 TASK_ASSIGNED 时间线，否则用任务行 created_at */
    private void backfillTaskAssignedAt() {
        try {
            if (!tableExists("tasks")) {
                return;
            }
            Integer col = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() AND table_name = 'tasks' AND column_name = 'assigned_at'",
                    Integer.class);
            if (col == null || col == 0) {
                return;
            }
            int byCreated = jdbcTemplate.update("UPDATE tasks SET assigned_at = created_at WHERE assigned_at IS NULL");
            int byTimeline = 0;
            if (tableExists("task_timeline_events")) {
                byTimeline = jdbcTemplate.update(
                        """
                                UPDATE tasks t
                                INNER JOIN (
                                  SELECT task_id, MIN(created_at) AS ca
                                  FROM task_timeline_events
                                  WHERE event_type = 'TASK_ASSIGNED'
                                  GROUP BY task_id
                                ) e ON t.id = e.task_id
                                SET t.assigned_at = e.ca
                                """);
            }
            if (byCreated > 0 || byTimeline > 0) {
                log.info("已回填 tasks.assigned_at：缺省补 created_at {} 行，按时间线覆盖 {} 行", byCreated, byTimeline);
            }
        } catch (Exception e) {
            log.warn("回填 assigned_at 跳过: {}", e.getMessage());
        }
    }

    /**
     * 帖子正文旧库多为 TEXT（约 64KB），富文本/内嵌图易超限；改为 LONGTEXT（MySQL 单字段约 4GB 上限）。
     * 超大附件仍应走 MinIO + post_files，勿把整文件二进制塞进 content。
     */
    private void widenPostsContentToLongtext() {
        try {
            if (!tableExists("posts")) {
                return;
            }
            String dataType = jdbcTemplate.queryForObject(
                    """
                            SELECT DATA_TYPE FROM information_schema.COLUMNS
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'posts' AND COLUMN_NAME = 'content'
                            """,
                    String.class);
            if (dataType == null) {
                return;
            }
            if ("longtext".equalsIgnoreCase(dataType)) {
                return;
            }
            jdbcTemplate.execute(
                    "ALTER TABLE posts MODIFY COLUMN content LONGTEXT NOT NULL COMMENT '帖子富文本 HTML；大附件应走 post_files/MinIO'");
            log.info("已扩展 posts.content 为 LONGTEXT（原类型: {}）", dataType);
        } catch (Exception e) {
            log.warn("扩展 posts.content 跳过: {}", e.getMessage());
        }
    }

    /** 论坛评论富文本可能很长（含大图 HTML）；旧库可能为 VARCHAR/TEXT，统一改为 MEDIUMTEXT。 */
    private void widenCommentsContentToMediumtext() {
        try {
            if (!tableExists("comments")) {
                return;
            }
            String dataType = jdbcTemplate.queryForObject(
                    """
                            SELECT DATA_TYPE FROM information_schema.COLUMNS
                            WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'comments' AND COLUMN_NAME = 'content'
                            """,
                    String.class);
            if (dataType == null) {
                return;
            }
            if ("mediumtext".equalsIgnoreCase(dataType) || "longtext".equalsIgnoreCase(dataType)) {
                return;
            }
            jdbcTemplate.execute(
                    "ALTER TABLE comments MODIFY COLUMN content MEDIUMTEXT NOT NULL COMMENT '评论富文本 HTML'");
            log.info("已扩展 comments.content 为 MEDIUMTEXT（原类型: {}）", dataType);
        } catch (Exception e) {
            log.warn("扩展 comments.content 跳过: {}", e.getMessage());
        }
    }
}
