-- 首次启动自动建表（幂等，不 DROP 已有数据）
SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

CREATE TABLE IF NOT EXISTS users (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  username VARCHAR(64) NOT NULL UNIQUE,
  display_name VARCHAR(128) DEFAULT NULL COMMENT '显示名称，空则界面用 username；非空时全局唯一（与 username 共用命名空间）',
  password VARCHAR(255) NOT NULL,
  avatar VARCHAR(512) DEFAULT NULL,
  role VARCHAR(32) NOT NULL DEFAULT 'USER' COMMENT 'ADMIN, USER',
  level_score INT NOT NULL DEFAULT 0 COMMENT '0-100',
  work_hour_simple_export_columns TEXT DEFAULT NULL COMMENT '个人简版工时导出列JSON，空=全站默认',
  work_hour_export_summary TINYINT(1) NOT NULL DEFAULT 1 COMMENT '员工：工时导出是否附带汇总区；管理端导出用系统设置',
  task_list_active_only TINYINT(1) NOT NULL DEFAULT 0 COMMENT '任务列表「仅看在办」偏好，跨端同步',
  banned_until DATETIME DEFAULT NULL COMMENT '封禁截止时间，NULL=未封禁；极大年份表示永久',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_users_display_name (display_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS project_categories (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  name VARCHAR(128) NOT NULL UNIQUE,
  default_std_hours DECIMAL(10,2) NOT NULL DEFAULT 0,
  sort_order INT NOT NULL DEFAULT 0,
  is_other TINYINT(1) NOT NULL DEFAULT 0 COMMENT '为1时表示「其他」类，创建项目时可自定义工时',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS projects (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  title VARCHAR(255) NOT NULL,
  content TEXT,
  level_limit INT NOT NULL DEFAULT 0 COMMENT '最低等级分要求',
  category VARCHAR(128) DEFAULT NULL,
  category_id BIGINT DEFAULT NULL,
  no_files_confirmed TINYINT(1) NOT NULL DEFAULT 0 COMMENT '管理员确认本项目无附件',
  std_work_hour DECIMAL(10,2) NOT NULL DEFAULT 0,
  last_completed_work_hours DECIMAL(10,2) DEFAULT NULL COMMENT '项目下最近一次完工入账工时',
  created_by BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_proj_user FOREIGN KEY (created_by) REFERENCES users(id),
  CONSTRAINT fk_proj_cat FOREIGN KEY (category_id) REFERENCES project_categories(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS project_files (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  project_id BIGINT NOT NULL,
  file_hash VARCHAR(128) NOT NULL,
  object_key VARCHAR(512) NOT NULL,
  original_name VARCHAR(512) DEFAULT NULL,
  file_size BIGINT DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_pfile_proj FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE,
  KEY idx_pfile_proj (project_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS level_tiers (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  sort_order INT NOT NULL DEFAULT 0,
  label VARCHAR(64) NOT NULL COMMENT '头衔名称，如初级/中级',
  band_min INT NOT NULL COMMENT '用户等级分区间下限（含），与项目「等级下限」选项对应',
  band_max INT NOT NULL COMMENT '用户等级分区间上限（含）',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_level_tiers_sort (sort_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- pending_log_hours：管理员打回时可选指定「下次审核通过时计入的工时」，为空则仍按起止时间计算

CREATE TABLE IF NOT EXISTS tasks (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  title VARCHAR(255) DEFAULT NULL COMMENT '展示标题，默认可由项目名生成',
  project_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL COMMENT '被指员工',
  status VARCHAR(32) NOT NULL DEFAULT 'PENDING_ACCEPT',
  start_time DATETIME DEFAULT NULL,
  end_time DATETIME DEFAULT NULL,
  submit_deadline DATETIME DEFAULT NULL COMMENT '提交/返工截止时间',
  reject_reason TEXT COMMENT '员工驳回或管理员打回富文本',
  delay_count INT NOT NULL DEFAULT 0,
  reject_apply_count INT NOT NULL DEFAULT 0 COMMENT '员工申请驳回次数',
  rework_round INT NOT NULL DEFAULT 0 COMMENT '打回返工轮次',
  rework_deadline DATETIME DEFAULT NULL COMMENT '打回后重做截止时间',
  assigned_at DATETIME DEFAULT NULL COMMENT '任务下发/改派给当前负责人的时间',
  std_work_hour_snapshot DECIMAL(10,2) DEFAULT NULL COMMENT '分配时锁定的项目标准工时',
  pending_delay_minutes INT DEFAULT NULL COMMENT '员工申请延期分钟数，待管理员审核',
  delivery_content MEDIUMTEXT DEFAULT NULL COMMENT '员工提交审核时的交付富文本 HTML',
  deadline_remind_sent TINYINT(1) NOT NULL DEFAULT 0 COMMENT '截止前15分钟提醒是否已发',
  pending_log_hours DECIMAL(10,2) DEFAULT NULL COMMENT '打回时可指定：下次审核通过时按此工时计入',
  negotiation_reopen_book_pending TINYINT(1) NOT NULL DEFAULT 0 COMMENT '协商重开：下次审核通过更新原完工记录',
  pending_reapprove_reuse_worklog TINYINT(1) NOT NULL DEFAULT 0 COMMENT '保留原入账打回：下次审核通过复用原 work_log',
  send_back_undo_snapshot MEDIUMTEXT DEFAULT NULL COMMENT '打回前任务状态JSON，用于撤销打回',
  last_admin_send_back_content MEDIUMTEXT DEFAULT NULL COMMENT '管理员最近一次打回说明，与员工申请不接受说明分离',
  admin_direct_cancel_remark MEDIUMTEXT DEFAULT NULL COMMENT '待接受阶段管理员直撤时可选备注，用于列表展示',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  CONSTRAINT fk_task_proj FOREIGN KEY (project_id) REFERENCES projects(id),
  CONSTRAINT fk_task_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 已接收后管理员申请撤销/删除；负责人审批；任务行删除后本表仍作审计用（不建 tasks 外键级联删）
CREATE TABLE IF NOT EXISTS task_termination_requests (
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
  task_deleted_at DATETIME DEFAULT NULL COMMENT 'DELETE 且负责人同意后物理删除完成时间',
  KEY idx_ttr_task (task_id),
  KEY idx_ttr_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS task_timeline_events (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  task_id BIGINT NOT NULL,
  event_type VARCHAR(128) NOT NULL COMMENT '见 TaskTimelineEventType 常量',
  content_html MEDIUMTEXT,
  rework_round INT DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_tte_task (task_id),
  CONSTRAINT fk_tte_task FOREIGN KEY (task_id) REFERENCES tasks(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS work_logs (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  task_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  actual_hours DECIMAL(10,2) NOT NULL DEFAULT 0,
  is_rework TINYINT(1) NOT NULL DEFAULT 0,
  remark VARCHAR(512) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_wl_task FOREIGN KEY (task_id) REFERENCES tasks(id),
  CONSTRAINT fk_wl_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS file_storage_dedup (
  file_hash VARCHAR(128) PRIMARY KEY,
  object_key VARCHAR(512) NOT NULL,
  content_type VARCHAR(128) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS task_files (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  task_id BIGINT NOT NULL,
  timeline_event_id BIGINT DEFAULT NULL COMMENT '关联 task_timeline_events.id，提交审核后写入；NULL=草稿',
  file_type VARCHAR(16) NOT NULL COMMENT 'FILE, VIDEO',
  file_hash VARCHAR(128) NOT NULL,
  object_key VARCHAR(512) NOT NULL,
  original_name VARCHAR(512) DEFAULT NULL,
  file_size BIGINT DEFAULT 0,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_tf_task FOREIGN KEY (task_id) REFERENCES tasks(id),
  KEY idx_tf_hash (file_hash),
  KEY idx_tf_timeline (timeline_event_id),
  CONSTRAINT fk_tf_tte FOREIGN KEY (timeline_event_id) REFERENCES task_timeline_events(id) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS work_hour_adjustments (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  task_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  old_hours DECIMAL(10,2) NOT NULL,
  new_hours DECIMAL(10,2) NOT NULL,
  reason VARCHAR(512) DEFAULT NULL,
  reason_html MEDIUMTEXT DEFAULT NULL COMMENT '申请说明富文本',
  attachments_json TEXT DEFAULT NULL COMMENT '附件 JSON 数组',
  status VARCHAR(32) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING,PENDING_ADMIN,CONFIRMED,REJECTED,ADMIN_DECLINED',
  initiator VARCHAR(16) NOT NULL DEFAULT 'ADMIN' COMMENT 'ADMIN, EMPLOYEE',
  admin_approver_id BIGINT DEFAULT NULL COMMENT '员工发起时：审批通过的管理员',
  created_by BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  responded_at DATETIME DEFAULT NULL,
  respond_reject_reason VARCHAR(512) DEFAULT NULL COMMENT '员工拒绝调整说明摘要',
  respond_reject_reason_html MEDIUMTEXT DEFAULT NULL COMMENT '员工拒绝原因富文本',
  admin_decline_reason VARCHAR(512) DEFAULT NULL COMMENT '管理员驳回员工申请说明摘要',
  admin_decline_reason_html MEDIUMTEXT DEFAULT NULL COMMENT '管理员驳回原因富文本',
  CONSTRAINT fk_wha_task FOREIGN KEY (task_id) REFERENCES tasks(id),
  CONSTRAINT fk_wha_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_wha_creator FOREIGN KEY (created_by) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS announcements (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  title VARCHAR(255) NOT NULL,
  content TEXT NOT NULL,
  is_mandatory TINYINT(1) NOT NULL DEFAULT 1,
  is_pinned TINYINT(1) NOT NULL DEFAULT 0,
  sort_level INT NOT NULL DEFAULT 0,
  require_confirm TINYINT(1) NOT NULL DEFAULT 1,
  attachments_json TEXT DEFAULT NULL COMMENT '公告附件JSON',
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS user_announcement_reads (
  user_id BIGINT NOT NULL,
  announcement_id BIGINT NOT NULL,
  read_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  view_count INT NOT NULL DEFAULT 0,
  last_view_at DATETIME DEFAULT NULL,
  confirmed_at DATETIME DEFAULT NULL,
  PRIMARY KEY (user_id, announcement_id),
  CONSTRAINT fk_uar_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_uar_ann FOREIGN KEY (announcement_id) REFERENCES announcements(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS posts (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  title VARCHAR(255) NOT NULL,
  content LONGTEXT NOT NULL COMMENT '帖子富文本 HTML；大附件应走 post_files/MinIO，勿整文件塞入正文',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_post_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS post_files (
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
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS comments (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  post_id BIGINT NOT NULL,
  parent_id BIGINT DEFAULT NULL,
  user_id BIGINT NOT NULL,
  content MEDIUMTEXT NOT NULL COMMENT '评论富文本 HTML',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_c_post FOREIGN KEY (post_id) REFERENCES posts(id),
  CONSTRAINT fk_c_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS post_views (
  user_id BIGINT NOT NULL,
  post_id BIGINT NOT NULL,
  view_count INT NOT NULL DEFAULT 0,
  last_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (user_id, post_id),
  KEY idx_pv_post (post_id),
  CONSTRAINT fk_pv_user FOREIGN KEY (user_id) REFERENCES users(id),
  CONSTRAINT fk_pv_post FOREIGN KEY (post_id) REFERENCES posts(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS post_likes (
  post_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (post_id, user_id),
  CONSTRAINT fk_pl_post FOREIGN KEY (post_id) REFERENCES posts(id),
  CONSTRAINT fk_pl_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS post_favorites (
  post_id BIGINT NOT NULL,
  user_id BIGINT NOT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (post_id, user_id),
  CONSTRAINT fk_pfav_post FOREIGN KEY (post_id) REFERENCES posts(id) ON DELETE CASCADE,
  CONSTRAINT fk_pfav_user FOREIGN KEY (user_id) REFERENCES users(id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS notifications (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT NOT NULL,
  title VARCHAR(255) NOT NULL,
  content VARCHAR(1024) DEFAULT NULL,
  is_read TINYINT(1) NOT NULL DEFAULT 0,
  type VARCHAR(64) DEFAULT NULL,
  ref_id BIGINT DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES users(id),
  KEY idx_notif_user_read (user_id, is_read)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS operation_logs (
  id BIGINT PRIMARY KEY AUTO_INCREMENT,
  user_id BIGINT DEFAULT NULL,
  username VARCHAR(64) DEFAULT NULL,
  action VARCHAR(128) NOT NULL,
  detail TEXT,
  ip VARCHAR(64) DEFAULT NULL,
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  KEY idx_op_time (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE IF NOT EXISTS sys_settings (
  setting_key VARCHAR(128) PRIMARY KEY,
  setting_value TEXT,
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

SET FOREIGN_KEY_CHECKS = 1;
