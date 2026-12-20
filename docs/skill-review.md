# Skill 使用记录（第 4 周 · 代码审查）

第 4 周清单要求"用 Skill 审查并留下记录"。本文件是完整存档：用了哪个 Skill、怎么跑、初筛出来什么、
人工怎么判断、采纳了什么、改完怎么复验。

## 1. 用的 Skill

| 项 | 内容 |
|---|---|
| 名称 | `java-code-review-report`（代码审查 Skill） |
| 安装位置 | `C:\Users\Yang_\.workbuddy\skills\java-code-review-report\` |
| 组成 | `SKILL.md`（流程）、`references/review-rules.md`（审查规则）、`references/report-format.md`（报告格式）、`scripts/scan_patterns.py`（规则扫描脚本） |
| 调用方式 | 在项目根目录执行脚本，先机器初筛，再按 `review-rules.md` 人工逐条确认 |

```bash
# 在 D:\project\java\week04 下执行（Windows 用 python，不是 python3）
python "C:\Users\Yang_\.workbuddy\skills\java-code-review-report\scripts\scan_patterns.py" \
  src/main --ext .java,.xml,.yml --format md
```

## 2. 初筛结果（13 条候选）

脚本输出 `Total candidates: 13`，并自带提示 `candidates only. Verify context before reporting.`
—— 脚本只负责"可疑"，**是不是真问题必须人看上下文**。

| # | 位置 | 规则类别 | 脚本提示 | 人工结论 |
|---|---|---|---|---|
| 1 | `common/GlobalExceptionHandler.java:92` | DYNAMIC_TABLE | possible dynamic table name concatenation | 误报。`"不支持 " + e.getMethod() + " 方法"` 是拼错误提示文案，不是拼 SQL |
| 2 | `controller/HealthController.java:23` | MYBATIS | MyBatis `${}` direct substitution | 误报。`@Value("${app.version}")` 是 Spring 占位符，不是 MyBatis `${}` |
| 3 | `service/CommentService.java:94` | DYNAMIC_TABLE | 同上 | 误报。`"评论 " + id + " 不存在"` 是异常消息 |
| 4 | `service/CommentService.java:100` | DYNAMIC_TABLE | 同上 | 误报。`"任务 " + taskId + " 不存在"` |
| 5 | `service/CommentService.java:106` | DYNAMIC_TABLE | 同上 | 误报。`"项目 " + projectId + " 不存在"` |
| 6 | `service/ProjectService.java:178` | DYNAMIC_TABLE | 同上 | 误报。`"项目 " + id + " 不存在"` |
| 7 | `service/ProjectService.java:196` | DYNAMIC_TABLE | 同上 | 误报。`"项目名称 " + name + " 已存在"` |
| 8 | `service/TaskService.java:235` | DYNAMIC_TABLE | 同上 | 误报。`"项目 " + projectId + " 不存在"` |
| 9 | `service/TaskService.java:240` | DYNAMIC_TABLE | 同上 | 误报。`"任务 " + id + " 不存在"` |
| 10 | `resources/application.yml:20` | MYBATIS | MyBatis `${}` direct substitution | 误报。`${DB_URL:...}` 是 Spring 的"环境变量 + 默认值"写法，且这正是上一轮采纳的修复结果 |
| 11 | `resources/application.yml:21` | MYBATIS | 同上 | 误报。`${DB_USER:root}` 同上 |
| 12 | `resources/application.yml:23` | MYBATIS | 同上 | 误报。`${DB_PASSWORD:123456}` 同上；默认值是本地教学库，见 §4 |
| 13 | `resources/mapper/CommentMapper.xml:9` | CODE_QUALITY | SELECT * | 误报。命中的是 XML 注释里的文字"列名显式列出，不用 SELECT *"，真正的 SQL 是显式列出的 |

结论：**13 条全部为误报**，没有一条是真漏洞。这是正常的——规则扫描器的价值在于"不漏"，代价是误报多；
人为判断的价值就在于能说清楚每一条"为什么不是"。

## 3. 人工通读另外发现并采纳的 2 项

初筛之外，按 `review-rules.md` 通读了 `src/main` 全部代码，采纳 2 项并已改完：

### 采纳 1：连接信息写死在配置里 → 外置为环境变量

- **位置**：`src/main/resources/application.yml` 的 `spring.datasource.url`
- **问题**：JDBC 连接串写死 `localhost:3306/task_api`，换机器/换库要改配置再提交；账号密码同理。
- **改法**：`url` / `username` / `password` 全部改成 `环境变量:默认值` 形式，默认值保留本地教学环境，开箱即用。

```yaml
# 改前
url: jdbc:mysql://localhost:3306/task_api?createDatabaseIfNotExist=true&...
# 改后
url: ${DB_URL:jdbc:mysql://localhost:3306/task_api?createDatabaseIfNotExist=true&...}
username: ${DB_USER:root}
password: ${DB_PASSWORD:123456}
```

- **同步**：`src/test/resources/application.yml` 也改成 `${TEST_DB_URL:...task_api_test...}`。
- **验证**：`mvn test` 全绿；说明默认值生效、不配环境变量也能跑。

### 采纳 2：状态字符串散落三处 → 收敛成 `TaskStatus` 枚举

- **问题**：`"TODO"` / `"DOING"` / `"DONE"` 这三个字符串同时散落在 ① 自定义校验器 `TaskStatusValidator`（合法值列表）
  ② `TaskService` 的默认状态 ③ 状态流转判断（`"TODO".equals(from)` 这种 if 链）里。三处各写一份，
  以后加一个状态（比如 `CANCELLED`）要改三个地方，漏一个就出现"校验放行、流转 409"的诡异现象。
- **改法**：新增 `common/TaskStatus.java`，把三件事收进一个枚举：
  - `from(String)` / `isValid(String)`：唯一合法值来源，`TaskStatusValidator` 改为调用它
  - `canTransitionTo(TaskStatus)`：状态机规则唯一来源（`TODO→DOING`；`DOING→TODO/DONE`；`DONE→DOING`）
  - `TaskService` 的默认状态、流转判断全部改用枚举比较，不再出现裸字符串
- **踩到的坑**：重构后 13 个测试变红（`PagingApiTest` 6 + `TaskPageSearchTest` 7），报
  `status: 任务状态只能是 TODO、DOING 或 DONE`。原因是 `isValid(null)` 返回了 `false`，
  而列表查询不传 `status` 时参数就是 `null` → 改成 `value == null || from(value).isPresent()`，**null 必须放行**。74/74 恢复全绿。
- **验证**：`TaskStatusFlowTest` 11 个用例覆盖合法/非法流转与日志，`mvn test` 74/74。

## 4. 驳回项与已知限制

| 项 | 结论 | 理由 |
|---|---|---|
| `application.yml` 的 `password: ${DB_PASSWORD:123456}` | 采纳为"已知、可接受" | 默认值只是本机教学库口令，已支持环境变量覆盖；仓库里放真实生产密码才是问题 |
| 异常消息里的字符串拼接（8 处） | 驳回 | 仅用于返回给前端的提示文案，不进入任何 SQL；MyBatis 全部 `#{}` 预编译 |
| MyBatis XML 的 SQL | 驳回 | 表名写死、参数全部 `#{}`，`<if>` 里只是拼条件片段，无 `${}` 动态表名；`CommentMapper.xml` 无注入面 |
| `LIKE '%关键字%'` 未转义通配符 | **已知限制（LOW-01）** | `#{}` 已防注入；但用户输入 `%` 会当通配符，`q=%` 能匹配全部。属查询语义问题，非安全问题。数据量大时还会因前导 `%` 走不了索引。后续要修可加 `ESCAPE` 或在 Service 里转义 `%`、`_` |
| `SELECT *` | 误报 | 实际 SQL 已显式列出全部列 |

## 5. 改完复验

| 复验项 | 命令 | 结果 |
|---|---|---|
| 全量自动化测试 | `mvn test` | **74 个用例，0 失败**（11 个测试类） |
| 核心流程冒烟 | `bash scripts/check-api.sh` | **29 / 29 通过** |
| 空库启动 | 删库后 `java -jar target/task-api-0.4.0.jar` | Flyway 自动执行 V1→V2，5 张表（含 `flyway_schema_history`），`/actuator/health` = UP |
| 复审扫描 | 再跑一次 `scan_patterns.py` | 13 条候选，均为上述误报，无新增 |

## 6. 一句话总结

这个 Skill 的脚本初筛给出 13 条候选，**全部是误报**；真正的 2 个改进（连接串外置、状态枚举收敛）
来自按 Skill 的审查规则做的人工通读。记录这份"13 条为什么都不是问题"的清单，本身就是审查的一部分。
