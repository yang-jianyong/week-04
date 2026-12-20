# ER 图与数据库设计（第 4 周：4 张表）

第 4 周在第 3 周 `project` / `task` 两张表的基础上，新增 `task_comment`（评论）和 `task_status_log`（状态流转日志）。
4 张表的建表语句全部由 Flyway 迁移文件管理，**应用启动时自动执行**，不需要手工跑 SQL：

| 迁移文件 | 建了什么 | 对应周 |
|---|---|---|
| `db/migration/V1__init_schema.sql` | `project`、`task` | 第 3 周 |
| `db/migration/V2__comment_and_status_log.sql` | `task_comment`、`task_status_log` | **第 4 周新增** |

> 铁律：已经执行过的迁移文件**不许改内容**（Flyway 会核对校验和，改了启动直接报 `Migration checksum mismatch`）。
> 之后要改表结构，一律新增 `V3__xxx.sql`。

## 1. ER 图

```mermaid
erDiagram
    PROJECT ||--o{ TASK : "包含"
    TASK ||--o{ TASK_COMMENT : "拥有"
    TASK ||--o{ TASK_STATUS_LOG : "记录流转"

    PROJECT {
        bigint id PK "自增主键"
        varchar name UK "项目名称，最多 50，唯一"
        varchar description "描述，最多 500"
        datetime created_at "创建时间"
        datetime updated_at "更新时间"
    }

    TASK {
        bigint id PK "自增主键"
        bigint project_id FK "所属项目 id（普通索引）"
        varchar title "标题，最多 50"
        varchar description "描述，最多 500"
        varchar status "TODO / DOING / DONE"
        datetime created_at "创建时间"
        datetime updated_at "更新时间"
    }

    TASK_COMMENT {
        bigint id PK "自增主键"
        bigint task_id FK "所属任务 id（普通索引）"
        varchar content "评论内容，最多 500"
        varchar author "评论人，最多 30"
        datetime created_at "创建时间"
        datetime updated_at "更新时间"
    }

    TASK_STATUS_LOG {
        bigint id PK "自增主键"
        bigint task_id FK "任务 id（普通索引）"
        varchar from_status "变更前状态"
        varchar to_status "变更后状态"
        varchar note "流转说明，最多 200，可空"
        varchar operator "操作人，默认 system"
        datetime created_at "记录时间（只写不改）"
    }
```

三条关系，全部是 **1 : N**：

- 一个项目包含多条任务：`task.project_id -> project.id`
- 一个任务拥有多条评论：`task_comment.task_id -> task.id`
- 一个任务有多条状态流转记录：`task_status_log.task_id -> task.id`

**为什么评论表没有 `project_id`**：评论属于任务，项目通过任务间接关联。
所以"查某个项目下的所有评论"必须走 `task_comment JOIN task`，这正是第 4 周关联查询的考点（见第 6 节）。

## 2. 建表语句（节选 V2）

```sql
CREATE TABLE task_comment (
    id         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
    task_id    BIGINT UNSIGNED NOT NULL                COMMENT '所属任务 ID',
    content    VARCHAR(500)    NOT NULL                COMMENT '评论内容',
    author     VARCHAR(30)     NOT NULL                COMMENT '评论人',
    created_at DATETIME        NOT NULL                COMMENT '创建时间',
    updated_at DATETIME        NOT NULL                COMMENT '更新时间',
    PRIMARY KEY (id),
    KEY idx_comment_task (task_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT '任务评论';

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
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT '任务状态流转日志';
```

`project` / `task` 的建表语句在 `V1__init_schema.sql`，与第 3 周一致。

## 3. 字段类型的选择理由

| 字段 | 类型 | 为什么不是别的 |
|---|---|---|
| `id` | `BIGINT UNSIGNED` | `INT` 到 21 亿就溢出；`UNSIGNED` 砍掉负数区间，容量翻倍 |
| `name` / `title` | `VARCHAR(50)` | 和 DTO 上的 `@Size(max = 50)` 对齐，校验与表结构一致才不会"校验通过、插入报错" |
| `description` | `VARCHAR(500)` | 500 以内能整行存；真需要长文再换 `TEXT` |
| `content` | `VARCHAR(500)` | 与 `CommentCreateRequest` 的 `@Size(max = 500)` 对齐 |
| `author` / `operator` | `VARCHAR(30)` | 与 DTO 的 `@Size(max = 30)` 对齐 |
| `note` | `VARCHAR(200)`，可空 | DTO 上**故意没加 `@Size`**：长度校验放在 Service 写库之后，用来演示事务回滚 |
| `status` / `from_status` / `to_status` | `VARCHAR(10)` | 可读性优先；合法值由 `TaskStatus` 枚举 + 状态机在应用层保证 |
| `created_at` / `updated_at` | `DATETIME` | **不用 `TIMESTAMP`**：TIMESTAMP 会随时区换算，换机器或改时区后数据会"漂"；DATETIME 存字面时间 |
| 字符集 | `utf8mb4` | MySQL 的 `utf8` 是最多 3 字节的阉割版，存不进 emoji 和部分生僻字 |
| 表名 `task_comment` | 不叫 `comment` | `COMMENT` 是 MySQL 关键字，容易在 SQL 里踩坑 |

## 4. 索引设计

| 索引 | 所在表 | 服务哪个查询 |
|---|---|---|
| `PRIMARY KEY (id)` | 4 张表 | 主键查询、`selectById`、`updateById`、`deleteById` |
| `uk_project_name (name)` | `project` | 业务唯一性：项目重名直接 409；顺带加速按名称精确查 |
| `idx_task_project (project_id)` | `task` | `WHERE project_id = ?`（某项目下的任务；也是 JOIN 的驱动条件） |
| `idx_task_status (status)` | `task` | `WHERE status = ?`（按状态筛选） |
| `idx_comment_task (task_id)` | `task_comment` | `WHERE task_id = ?`（某任务的评论）；**同时加速三表 JOIN 和按项目统计评论** |
| `idx_log_task (task_id)` | `task_status_log` | `WHERE task_id = ?` 回放某任务的状态历史；删任务/项目时按 task_id 批量删 |

三条原则：

1. **给 WHERE / JOIN / ORDER BY 用到的列建索引**，其他一律不建
2. **低区分度单列索引价值有限**：`status` 只有 3 个值，数据量大时 MySQL 可能直接全表扫；真到那一步应建联合索引 `(project_id, status)`。本周数据量小，先不优化
3. **`LIKE '%关键字%'` 用不上索引**：前导 `%` 让 B+ 树无法定位起点，`keyword` 搜索数据量大时会慢，这是设计取舍，不是 bug

## 5. 为什么没加外键约束

`task.project_id`、`task_comment.task_id`、`task_status_log.task_id` 都只建了普通索引，没有 `FOREIGN KEY ... REFERENCES`。

**加外键的好处**：数据库层面保证不会出现孤儿行，删除父行时行为明确（`ON DELETE CASCADE` 或 `RESTRICT`）。

**不加的理由（本周的选择）**：

1. 清库重建简单：不用记 `DROP TABLE` 的先后顺序
2. 自动化测试清表简单：`@BeforeEach` 里按 日志 → 评论 → 任务 → 项目 的顺序 `DELETE`，不会被约束挡住
3. 以后拆表 / 分库分表时跨库外键根本不存在，早一点习惯"应用层保证一致性"更平滑

**代价：一致性全部靠代码 + 事务保证**。对应到代码就是三处"应用层外键"：

| 关系 | 代码里的保证 | 测试 |
|---|---|---|
| 任务必须属于存在的项目 | `TaskService.create` 先 `requireProject(projectId)`，不存在抛 404 | `TaskApiTest` |
| 评论必须属于存在的任务 | `CommentService.create` 先 `requireTask(taskId)`，不存在抛 404 | `CommentApiTest` |
| 删项目要删干净 | `ProjectService.delete` 同一事务内：删评论 → 删日志 → 删任务 → 删项目 | `CascadeDeleteTest` |
| 删任务要删干净 | `TaskService.delete` 同一事务内：删评论 → 删日志 → 删任务 | `CascadeDeleteTest` |

**如果老师要求体现约束**，加上即可：

```sql
ALTER TABLE task
    ADD CONSTRAINT fk_task_project FOREIGN KEY (project_id)
    REFERENCES project (id) ON DELETE CASCADE;
ALTER TABLE task_comment
    ADD CONSTRAINT fk_comment_task FOREIGN KEY (task_id)
    REFERENCES task (id) ON DELETE CASCADE;
ALTER TABLE task_status_log
    ADD CONSTRAINT fk_log_task FOREIGN KEY (task_id)
    REFERENCES task (id) ON DELETE CASCADE;
```

加了之后 `@BeforeEach` 清表顺序必须改成"先子后父"，`DROP TABLE` 同样。

## 6. 关联查询与索引的对应关系

```sql
-- 评论三表 JOIN（CommentMapper.xml）
FROM task_comment c
JOIN task t    ON t.id = c.task_id        -- 走 task 主键
JOIN project p ON p.id = t.project_id     -- 走 project 主键
WHERE c.content LIKE ... OR t.title LIKE ...
  AND c.task_id = ?                       -- 走 idx_comment_task
  AND t.project_id = ?                    -- 走 idx_task_project
ORDER BY c.id DESC
```

| 查询 | 走的索引 |
|---|---|
| `GET /api/tasks/{id}/comments`（按任务查评论） | `idx_comment_task` |
| `GET /api/comments?projectId=x`（按项目查评论） | `idx_task_project` 找任务 → `idx_comment_task` 找评论 |
| `GET /api/projects/{id}/summary`（评论数统计） | 同上，`COUNT(*)` 覆盖 |
| `GET /api/tasks/{id}/status-logs` | `idx_log_task` |

**一个容易漏的点**：`task_comment` 只有 `task_id`，没有 `project_id`。如果按项目查评论时不去 JOIN 任务，就只能全表扫评论再逐条回查任务。加了 JOIN + 两个索引，才是正确写法。

## 7. 时间字段怎么填

不靠 SQL 的 `DEFAULT CURRENT_TIMESTAMP`，靠应用层的 `MyMetaObjectHandler`：

- 实体上 `@TableField(fill = FieldFill.INSERT)` → insert 时填 `createdAt`
- 实体上 `@TableField(fill = FieldFill.INSERT_UPDATE)` → insert 和 update 都刷新 `updatedAt`

`TaskStatusLog` 只有 `createdAt`（日志只写不改），所以只标 `INSERT`。
`TaskService.changeStatus` 里条件更新用的是 `LambdaUpdateWrapper`（不经过实体填充），所以 `updatedAt` 要手动 `.set(Task::getUpdatedAt, LocalDateTime.now())`。

好处是时间来自应用服务器，时区统一由 JVM 决定；交给 MySQL 的 `DEFAULT CURRENT_TIMESTAMP` 时，应用和数据库时区不一致会相差 8 小时。
代价是绕过应用直接 `INSERT` 的 SQL（比如手工补数据）必须自己写时间，因为列是 `NOT NULL` 且没有默认值。
