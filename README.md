# Task API · 第 4 周（综合项目：项目 / 任务 / 评论 + 状态流转 + 关联查询）

Spring Boot 3.5.16 + Java 17 + MyBatis-Plus 3.5.19 + MySQL 8 + Flyway

> 周目标：把前 3 周的知识组合成任务管理 API 测试版。
> 本仓库在第 3 周（MySQL 版 CRUD + 分页 + 事务）基础上，补齐 **评论模块**、**关联查询**、**状态机 + 流转日志**，
> 并从空数据库一键启动（建库、建表全在启动过程完成）。

## 相比第 3 周加了什么

| 模块 | 第 4 周新增 | 关键实现 |
|---|---|---|
| 评论 | `task_comment` 表 + 4 个接口（增 / 按任务查 / 全局关联查 / 删） | `CommentService`、`CommentMapper.xml` |
| 关联查询 | 评论 → 任务 → 项目 三表 JOIN；项目概览跨表统计评论数 | `CommentMapper.selectCommentViews`、`countByProjectId` |
| 状态修改 | `PATCH /api/tasks/{id}/status`：状态机（TODO→DOING→DONE，可回退）+ 流转日志 | `TaskStatus` 枚举、`TaskService.changeStatus` |
| 事务 | 状态更新 + 写日志同事务；删任务/删项目级联删评论与日志 | `@Transactional(rollbackFor = Exception.class)` |
| 契约收紧 | `PUT /api/tasks/{id}` 不再接受 `status`（未知字段直接 400），状态只能走 PATCH | `TaskUpdateRequest`、`fail-on-unknown-properties` |
| Skill 审查 | 用 Skill `java-code-review-report` 审查 SQL 与测试，19 条建议人工采纳 4 项、驳回 15 项 | 见 [`docs/skill-review.md`](docs/skill-review.md) |

## 环境要求

- JDK 17+（本机 JDK 25 可运行）
- Maven 3.9+
- MySQL 8（默认 `127.0.0.1:3306`，`root / 123456`，可用环境变量 `DB_USER` / `DB_PASSWORD` / `DB_URL` 覆盖）

## 快速开始

```bash
# 1. 构建（自动跑 77 个测试，测试库 task_api_test，用完自动清表）
mvn clean package

# 2. 启动 —— 建库建表都在这一步自动完成，空数据库直接跑即可
java -jar target/task-api-0.4.0.jar
# 或者：mvn spring-boot:run
```

首次启动日志里会有两条迁移记录（V1 建 project/task，V2 建 task_comment/task_status_log）：

```
Migrating schema `task_api` to version "1 - init schema"
Migrating schema `task_api` to version "2 - comment and status log"
Successfully applied 2 migrations to schema `task_api`, now at version v2
```

想手动清库重来（会删掉 `task_api` 与 `task_api_test`）：

```bash
mysql -uroot -p < init.sql     # 只删库建库，表由下次启动的 Flyway 重建
```

核心流程冒烟（29 项断言，服务启动后执行）：

```bash
bash scripts/check-api.sh
```

Swagger 页面：<http://127.0.0.1:8080/swagger-ui.html>

## 接口清单（19 个业务接口）

### 项目管理

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/projects` | 新增项目，名称唯一（40901） |
| POST | `/api/projects/with-first-task` | **事务**：创建项目 + 首个任务，任务不合法则项目一起回滚 |
| GET | `/api/projects` | 分页 + 名称关键字 |
| GET | `/api/projects/{id}` | 项目详情 |
| GET | `/api/projects/{id}/summary` | **项目概览**：任务数 + 评论数（跨表统计） |
| GET | `/api/projects/{id}/tasks` | 项目下的任务分页（可按状态过滤） |
| PUT | `/api/projects/{id}` | 部分更新 |
| DELETE | `/api/projects/{id}` | 级联删除：任务 → 评论 / 状态日志 → 项目（同一事务） |

### 任务管理

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/tasks` | 新增任务，状态默认 `TODO` |
| GET | `/api/tasks` | 分页 + `status` / `projectId` / `keyword` 组合筛选 |
| GET | `/api/tasks/{id}` | 任务详情 |
| PUT | `/api/tasks/{id}` | 部分更新（`title` / `description`）；传 `status` → 400 |
| PATCH | `/api/tasks/{id}/status` | **状态流转**：状态机校验 + 写日志，返回本次日志 |
| GET | `/api/tasks/{id}/status-logs` | 状态流转历史（新的在前） |
| DELETE | `/api/tasks/{id}` | 级联删除该任务的评论、状态日志（同一事务） |

### 评论管理

| 方法 | 路径 | 说明 |
|---|---|---|
| POST | `/api/tasks/{taskId}/comments` | 给任务新增评论（`content` ≤ 500，`author` ≤ 30） |
| GET | `/api/tasks/{taskId}/comments` | 某任务的评论分页 + 内容关键字 |
| GET | `/api/comments` | **关联查询**：评论 + 任务标题/状态 + 项目名称；可按 `keyword` / `taskId` / `projectId` 筛选 |
| DELETE | `/api/comments/{id}` | 删除评论 |

### 错误码

| 错误码 | HTTP | 含义 |
|---|---|---|
| 0 | 200 / 201 | 成功 |
| 40001 / 40002 / 40003 | 400 | 参数校验失败 / 请求体格式不正确（含未知字段） / 参数类型不对 |
| 40401 / 40402 / 40403 / 40404 | 404 | 任务 / 接口 / 项目 / 评论不存在 |
| 40501 | 405 | 方法不支持 |
| 40901 | 409 | 项目名称已存在 |
| 40902 | 409 | 状态流转不合法（跳步、回退不允许、原状态不变） |
| 50000 | 500 | 服务器内部错误 |

## 状态机（第 4 周核心之一）

```
TODO ──开始──▶ DOING ──完成──▶ DONE
 ▲              │  │             │
 └────暂停──────┘  └──▶ ...      └──重新打开──▶ DOING
```

| 当前 \ 目标 | TODO | DOING | DONE |
|---|---|---|---|
| **TODO** | 409 无需变更 | ✅ 200 | ❌ 409 跳步 |
| **DOING** | ✅ 200 暂停 | 409 无需变更 | ✅ 200 完成 |
| **DONE** | ❌ 409 不允许直接退回 | ✅ 200 重新打开 | 409 无需变更 |

- 规则唯一来源：`common/TaskStatus.java` 的 `canTransitionTo`
- 非法流转返回 `409` + `code=40902`，**不写日志**
- 每次成功流转写一行 `task_status_log`（from/to/note/operator），`GET /api/tasks/{id}/status-logs` 可回放
- 更新语句带乐观守卫：`UPDATE task SET status=? WHERE id=? AND status=?`，并发下只有一个人成功
- `PUT /api/tasks/{id}` 里传 `status` 会被当作未知字段直接 400，无法绕过状态机

## 关联查询（第 4 周核心之二）

**1. 评论三表 JOIN**（`GET /api/comments`，SQL 在 `resources/mapper/CommentMapper.xml`）

```sql
SELECT c.id, c.task_id, t.title AS taskTitle, t.status AS taskStatus,
       t.project_id, p.name AS projectName, c.content, c.author, c.created_at
FROM task_comment c
JOIN task t    ON t.id = c.task_id
JOIN project p ON p.id = t.project_id
WHERE ...            -- <if> 动态拼 keyword / taskId / projectId
ORDER BY c.id DESC   -- LIMIT 由 MyBatis-Plus 分页插件追加
```

- 参数全部 `#{}` 预编译，不拼字符串；表名写死，无动态表名
- 评论表只有 `task_id`，没有 `project_id`：**按项目筛评论必须 JOIN task**，这就是关联查询的意义
- 返回元素是 `CommentView`（普通类，MyBatis 用 setter 填充；record 仍用于入参/手工组装的出参）

**2. 跨表统计**（`GET /api/projects/{id}/summary`）

```sql
SELECT COUNT(*) FROM task_comment c JOIN task t ON t.id = c.task_id WHERE t.project_id = #{projectId}
```

## 事务（第 4 周核心之三）

三处事务场景：

| 场景 | 方法 | 中途失败点（如何触发） | 反证 |
|---|---|---|---|
| 创建项目 + 首个任务 | `ProjectService.createWithFirstTask` | 项目 insert 后才发现首任务标题空白 | 去掉注解 → 项目残留 1 行 |
| **状态变更 + 流转日志**（新增） | `TaskService.changeStatus` | `UPDATE task` 之后才发现备注 > 200 字 | 去掉注解 → 2 个用例变红（状态变 DOING 回不去） |
| 级联删除 | `TaskService.delete` / `ProjectService.delete` | 多表删除任一步失败 | —— |

状态事务怎么验证（实测结果）：

```
# 正常：mvn test -Dtest=TaskStatusTxTest → 4/4 绿
# 反证：注释 TaskService.changeStatus 上的 @Transactional → 4 个用例 2 个失败
#   changeStatus_tooLongNote_rollsBackStatus      expected: "TODO"  （实际变成了 DOING）
#   changeStatus_throughHttp_tooLongNote_rollsBack expected: "TODO"
# 还原注解 → 4/4 绿
```

> `note` 故意不在 DTO 上加 `@Size`：校验放在写库之后，"中途失败"才真实发生。
> 若加在 DTO 上，请求根本进不了 Service，事务就无从验证。

## 测试（11 个测试类，77 个用例）

```
Tests run: 77, Failures: 0, Errors: 0, Skipped: 0
```

| 类 | 数量 | 覆盖 |
|---|---|---|
| `ProjectApiTest` | 12 | 项目 CRUD、重名 409、项目任务列表、接口层事务（2 个）、关键字 `%` 转义 |
| `ProjectTxTest` | 2 | 创建项目+首个任务事务回滚 / 成功 |
| `TaskApiTest` | 7 | 任务 CRUD、分页筛选、PATCH 改状态、PUT 传 status 被拒 |
| `TaskStatusFlowTest` | 11 | 状态机合法/非法流转、40902、日志倒序、默认 operator、参数校验 |
| `TaskStatusTxTest` | 4 | **第 4 周事务**：备注超长回滚（Service + HTTP 两层）、成功提交、非法流转不落日志 |
| `CascadeDeleteTest` | 4 | 删任务级联评论/日志、删项目四表级联、空项目删除、JOIN 无孤儿 |
| `CommentApiTest` | 11 | 评论新增/校验/按任务分页/关键字/隔离/删除 40404 |
| `CommentJoinQueryTest` | 9 | 三表 JOIN 字段、按项目/任务/关键字筛选、JOIN 分页、项目概览统计、关键字 `%` 转义 |
| `PagingApiTest` | 6 | 分页契约（默认值、返回 4 字段、不重不漏、边界、空表） |
| `TaskPageSearchTest` | 9 | 分页搜索（关键字收窄 total、翻页、组合、空串、越界、项目隔离、关键字 `%` 转义） |
| `ActuatorHealthTest` | 2 | `/actuator/health` 200 UP，`/actuator/info` 404 |

测试跑在 `task_api_test` 库，`@BeforeEach` 按 **日志 → 评论 → 任务 → 项目** 顺序清表（先子后父）。

> 事务测试类（`ProjectTxTest` / `TaskStatusTxTest`）上**故意没有** `@Transactional`：
> 加了之后外层事务会包住整个用例并统一回滚，断言永远通过，等于什么都没验。

## 目录结构

```
week04/
├── init.sql                                 重置数据库（只删库建库，表由 Flyway 建）
├── pom.xml                                  task-api 0.4.0
├── scripts/check-api.sh                     核心流程冒烟（29 项）
├── docs/
│   ├── er.md                                ER 图（4 张表）与设计说明
│   └── skill-review.md                      Skill 使用与验证记录（本周交付）
└── src/
    ├── main/java/com/example/taskapi/
    │   ├── common/       ApiResponse / ErrorCode / TaskStatus 枚举 / LikeKeyword / 全局异常
    │   ├── config/       MyBatis-Plus 分页插件 / 时间自动填充
    │   ├── controller/   Project / Task / Comment / Health 四个 Controller
    │   ├── dto/          入参出参 record（CommentView 为普通类，见其注释）
    │   ├── mapper/       ProjectMapper / TaskMapper / CommentMapper / TaskStatusLogMapper
    │   ├── model/        Project / Task / Comment / TaskStatusLog
    │   ├── service/      ProjectService / TaskService / CommentService
    │   └── validation/   @ValidTaskStatus 自定义校验
    ├── main/resources/
    │   ├── application.yml
    │   ├── db/migration/ V1__init_schema.sql、V2__comment_and_status_log.sql
    │   └── mapper/CommentMapper.xml
    └── test/java/...     11 个测试类 77 个用例
```

## 常见问题

| 现象 | 原因 | 处理 |
|---|---|---|
| 启动报 `Migration checksum mismatch` | 改了已执行过的 V1/V2 文件 | 别改旧迁移，新增 V3 文件 |
| 分页 total=0 或返回全表 | 缺 `mybatis-plus-jsqlparser` 或没注册分页拦截器 | 检查 pom 与 `MybatisPlusConfig` |
| PUT 任务报 400 `code=40002` | 请求体里带了 `status`（第 4 周已移出 PUT） | 改用 `PATCH /api/tasks/{id}/status` |
| 关键词 `%` 只搜到含 `%` 的记录 | 第 4 周审查 LOW-01 采纳后：关键字里的 `%`、`_`、`\` 已转义为字面量（`LikeKeyword.escape`） | 正常行为，见 `docs/skill-review.md`；要搜百分号直接传 `%` |
| 事务测试怎么都绿 | 测试类上加了 `@Transactional` | 去掉，改用 `@BeforeEach` 清表 |
| `@Transactional` 不生效 | 自调用 / 非 public / 异常被吞 | 从 Controller 外部调用、异常穿出方法 |
| 中文参数/JSON 乱码或 400 | URL 直接写中文 / 编码不对 | 用 `-G --data-urlencode`，JSON 用 UTF-8 |
| 端口 8080 被占 | 旧实例未关闭 | 关掉旧终端或用 `--server.port` 换端口 |

## 与第 4 周清单的对照

| 清单要求 | 交付 |
|---|---|
| 项目、任务、评论三个模块及关联查询 | 19 个接口；评论表 `task_comment`；`GET /api/comments` 三表 JOIN；`GET /api/projects/{id}/summary` 跨表统计 |
| 状态修改 + 一个事务场景 | `PATCH /api/tasks/{id}/status` 状态机 + `task_status_log`；`changeStatus` 同事务（反证 2 个用例变红） |
| 至少 12 个测试 | 77 个用例（11 个测试类），第 4 周新增 41 个 |
| 一份 Skill 使用记录 | `docs/skill-review.md`：`java-code-review-report` 对 SQL 与测试给出 19 条建议（规则审查 6 条 + 脚本初筛 13 条），人工采纳 4 条、驳回 15 条（逐条写理由），改完测试 77/77、冒烟 29/29 |
| 从空库启动并演示核心流程 | 删库后 `java -jar` 自动 Flyway v1→v2 建 4 表；`bash scripts/check-api.sh` → **29/29** |
| API 测试版；Git 标签 `week-04` | 版本 `0.4.0`；标签 `week-04` |
