-- 已存在库时执行一次（若列已存在会报错，可忽略）
ALTER TABLE tasks ADD COLUMN pending_delay_minutes INT NULL COMMENT '员工申请延期分钟数，待管理员审核';
ALTER TABLE tasks ADD COLUMN delivery_content MEDIUMTEXT NULL COMMENT '员工提交审核时的交付富文本 HTML';
