-- ============================================================
-- V2：评论表 + 任务状态流转日志表（第 4 周）
--
-- 只新增表，不动 V1 已经建好的 project / task。
-- V1 已经执行过的文件不允许再改内容（Flyway 校验和会报错），
-- 结构变更一律往后加 V3、V4……
--
-- 照旧不建外键：级联关系由 Service 的事务保证（见 docs/er.md）。
-- ============================================================

-- ------------------------------------------------------------
-- 评论表：一条评论属于一个任务
--   task_id 普通索引：按任务查评论是最高频的查询
--   表名不用 comment：COMMENT 是 MySQL 关键字，虽然能用，但容易在 SQL 里踩坑
-- ------------------------------------------------------------
CREATE TABLE task_comment (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    task_id    BIGINT UNSIGNED NOT NULL                COMMENT '所属任务 ID',
    content    VARCHAR(500)    NOT NULL                COMMENT '评论内容',
    author     VARCHAR(30)     NOT NULL                COMMENT '评论人',
    created_at DATETIME        NOT NULL                COMMENT '创建时间',
    updated_at DATETIME        NOT NULL                COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_comment_task (task_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT '任务评论';

-- ------------------------------------------------------------
-- 任务状态流转日志：每次合法的状态变更写一行
--   from_status / to_status 记录"从哪到哪"，配合 idx_log_task 按任务回放历史
--   note VARCHAR(200)：Service 里故意放在写库之后校验，用来演示事务回滚
-- ------------------------------------------------------------
CREATE TABLE task_status_log (
    id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    task_id     BIGINT UNSIGNED NOT NULL                COMMENT '任务 ID',
    from_status VARCHAR(10)     NOT NULL                COMMENT '变更前状态',
    to_status   VARCHAR(10)     NOT NULL                COMMENT '变更后状态',
    note        VARCHAR(200)             DEFAULT NULL    COMMENT '流转说明',
    operator    VARCHAR(30)     NOT NULL DEFAULT 'system' COMMENT '操作人',
    created_at  DATETIME        NOT NULL                COMMENT '创建时间',
    PRIMARY KEY (id),
    KEY idx_log_task (task_id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci COMMENT '任务状态流转日志';
