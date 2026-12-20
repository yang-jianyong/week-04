# Skill 使用与验证记录（第 4 周 · 代码审查）

> 一句话：用现成的 Skill `java-code-review-report` 对 **SQL 与测试代码**做辅助审查，得到 19 条建议
> （规则审查 6 条 + 脚本初筛 13 条）→ 人工逐条检查、**只采纳 4 条真问题**、驳回 15 条并写明理由 →
> 改完运行测试 **77/77**、冒烟 **29/29**。本文件就是这份验收记录。

| 项 | 内容 |
|---|---|
| 用的 Skill | `java-code-review-report`（现成 Skill，安装在 `C:\Users\Yang_\.workbuddy\skills\java-code-review-report\`） |
| 审查对象 | SQL：`db/migration/V1、V2`、`resources/mapper/CommentMapper.xml`、`init.sql`；测试：`src/test/java` 11 个测试类 |
| 执行人（审查） | 按 Skill 流程（`SKILL.md` + `references/review-rules.md`）执行 |
| 决策人（复核） | 人工逐条判定，记录见 §3 |
| 结论 | 采纳 4 项（第一轮 2 项 + 本轮 2 项）、驳回 15 项；`mvn test` **77/77**，`check-api.sh` **29/29**，复审扫描无新增 |

## 1. Skill 怎么用（照它的流程走）

| Skill 步骤 | 本项目怎么做的 |
|---|---|
| Step 1 确定范围 | SQL（迁移脚本、Mapper XML、init.sql）+ 测试代码；重点：SQL 安全、硬编码、魔法数字、测试覆盖 |
| Step 2 加载规则库 | 读 `references/review-rules.md`（硬编码 / 魔法数字 / SQL 安全 / 常规质量 / Java-MyBatis 特有） |
| Step 3 脚本初筛 | `python "C:\Users\Yang_\.workbuddy\skills\java-code-review-report\scripts\scan_patterns.py" src/main --ext .java,.xml,.yml --format md` → `Total candidates: 13` |
| Step 4 逐维度审查 | 脚本候选**逐条读上下文**（不能照单全收）；再按规则库对 SQL 与测试逐维度人工排查 |
| Step 5 出报告 | 按 `references/report-format.md` 出“摘要 + 详情”，本文件 §2-§4 即报告与复核记录 |

## 2. Skill 的建议摘要（审查报告）

| 严重级别 | 数量 | 说明 |
|---|---|---|
| Critical | 0 | 无 SQL 注入、无明文生产密钥、无无条件 UPDATE/DELETE 进入应用路径 |
| High | 0 | 无事务失效、无资源泄漏、无敏感信息入日志 |
| Medium | 3 | MED-01 连接信息硬编码、MED-02 魔法数字 200、MED-03 状态字符串散落（魔术字符串） |
| Low | 3 | LOW-01 LIKE 通配符未转义、LOW-02 疑似日志表排序索引、LOW-03 `init.sql` 无条件删库 |
| 脚本初筛候选 | 13 | 全部为误报，逐条驳回理由见 §4 |

**总体结论**：建议采纳 3 条 Medium 语义的改进 + 1 条 Low（LIKE 转义），其余驳回；没有阻断合并的 Critical / High。

## 3. 人工检查：19 条建议逐条判定，只采纳 4 条

| 编号 | Skill 建议 | 人工判定 | 理由 | 落地 |
|---|---|---|---|---|
| MED-01 | `application.yml` 写死 JDBC URL、账号、密码（规则 2.1 连接信息/凭证） | **采纳**（第一轮） | 换机器/换库要改配置再提交，凭证也不该进仓库 | 改为 `${DB_URL:默认值}` / `${DB_USER:root}` / `${DB_PASSWORD:123456}`；测试配置 `${TEST_DB_URL:...}` |
| MED-02 | 流转说明上限 `200` 在判断与提示语里各写一遍（规则 3.3 魔法数字） | **采纳**（本轮） | 同一业务规则两处硬编码，改一处漏一处就出现“拦截了但提示语还是旧数字” | `TaskService.MAX_NOTE_LENGTH = 200`，判断与提示语都用它 |
| MED-03 | `"TODO"/"DOING"/"DONE"` 散落在校验器、默认值、状态判断三处（规则 2.1 魔术字符串） | **采纳**（第一轮） | 加一个状态要改三处，漏一处就“校验放行、流转 409” | 新增 `common/TaskStatus` 枚举：`isValid` 唯一合法值来源、`canTransitionTo` 唯一状态机规则 |
| LOW-01 | LIKE 关键字未转义：`keyword=%` 命中全部记录（规则 4.3 / §5 正确性） | **采纳**（本轮） | 不是注入（`#{}` 已参数化），但 `%`、`_` 被当通配符，搜索结果错误 | 新增 `common/LikeKeyword.escape`，4 处关键字查询统一转义；新增 3 个回归用例 |
| LOW-02 | 疑似：`task_status_log` 按 `task_id` 查并按 `id DESC` 排，建议补 `(task_id, id)` 联合索引 | **驳回** | 误判：InnoDB 二级索引叶子节点自带主键，`idx_log_task(task_id)` 实际是 `(task_id, id)`，可反向扫描，不需要新索引 | 不改 |
| LOW-03 | `init.sql` 用 `DROP DATABASE IF EXISTS` 无条件删库 | **驳回** | 该文件用途就是本地重置库，注释已声明、不在应用运行路径；应用启动不会执行它 | 不改 |
| 脚本 13 条 | 见 §4 | **驳回（全部误报）** | 异常文案拼接被当动态表名、Spring 占位符被当 MyBatis `${}`、XML 注释被当 `SELECT *` 等 | 不改 |

汇总：**建议 19 条 → 采纳 4 条 → 驳回 15 条**。这就是“人工检查建议，只采用正确内容”。

## 4. 脚本初筛 13 条：逐条驳回理由

| # | 位置（现行号） | 类别 | 脚本提示 | 驳回理由 |
|---|---|---|---|---|
| 1 | `common/GlobalExceptionHandler.java:92` | DYNAMIC_TABLE | 可能动态拼接表名 | `"不支持 " + e.getMethod() + " 方法"` 是错误提示文案，不进入任何 SQL |
| 2 | `controller/HealthController.java:23` | MYBATIS | MyBatis `${}` 直接替换 | `@Value("${app.version}")` 是 Spring 占位符 |
| 3 | `service/CommentService.java:96` | DYNAMIC_TABLE | 同上 | `"评论 " + id + " 不存在"` 异常文案 |
| 4 | `service/CommentService.java:102` | DYNAMIC_TABLE | 同上 | `"任务 " + taskId + " 不存在"` 异常文案 |
| 5 | `service/CommentService.java:108` | DYNAMIC_TABLE | 同上 | `"项目 " + projectId + " 不存在"` 异常文案 |
| 6 | `service/ProjectService.java:181` | DYNAMIC_TABLE | 同上 | `"项目 " + id + " 不存在"` 异常文案 |
| 7 | `service/ProjectService.java:199` | DYNAMIC_TABLE | 同上 | `"项目名称 " + name + " 已存在"` 异常文案 |
| 8 | `service/TaskService.java:241` | DYNAMIC_TABLE | 同上 | `"项目 " + projectId + " 不存在"` 异常文案 |
| 9 | `service/TaskService.java:246` | DYNAMIC_TABLE | 同上 | `"任务 " + id + " 不存在"` 异常文案 |
| 10 | `resources/application.yml:20` | MYBATIS | 同上 | `${DB_URL:...}` 是 Spring 的“环境变量 + 默认值”，正是 MED-01 采纳后的写法 |
| 11 | `resources/application.yml:21` | MYBATIS | 同上 | `${DB_USER:root}` 同上 |
| 12 | `resources/application.yml:23` | MYBATIS | 同上 | `${DB_PASSWORD:123456}` 同上；默认值为教学库口令 |
| 13 | `resources/mapper/CommentMapper.xml:9` | CODE_QUALITY | `SELECT *` | 命中的是 XML 注释里的文字“列名显式列出，不用 SELECT *”，真实 SQL 是显式列 |

**为什么不能照单全收**：若把 #10-12 照改，等于删掉环境变量占位符，应用启动失败；若把 #1、#3-9 当 SQL 注入“修复”，白改一轮，还会把清晰的中文错误提示改得面目全非。人工复核的作用就是拦下这类误报。

## 5. 采纳项怎么改的（本轮 LOW-01、MED-02）

**LOW-01：LIKE 关键字转义**（新增 `common/LikeKeyword.java`，4 处调用）

```java
// 新增：转义 LIKE 通配符（MySQL 默认转义符是 \）
public static String escape(String keyword) {
    if (keyword == null) return null;
    return keyword.replace("\\", "\\\\")   // 先转义反斜杠自己
            .replace("%", "\\%")
            .replace("_", "\\_");
}

// 改前（四处，以 TaskService 为例）
.like(keyword != null && !keyword.isBlank(), Task::getTitle, keyword)
// 改后
String kw = keyword == null || keyword.isBlank() ? null : LikeKeyword.escape(keyword.trim());
.like(kw != null, Task::getTitle, kw)
```

调用点：`TaskService.queryPage`、`ProjectService.page`、`CommentService.pageByTask`、`CommentService.pageViews`（XML 里仍是 `LIKE CONCAT('%', #{keyword}, '%')`，转义在入参完成）。
`#{}` 参数化不变，SQL 文本不变；变的只是关键字的语义：`%` 只代表百分号本身。

**MED-02：魔法数字 200 提取常量**

```java
static final int MAX_NOTE_LENGTH = 200;   // 与 task_status_log.note VARCHAR(200) 对齐
...
if (note != null && note.length() > MAX_NOTE_LENGTH) {
    throw new BusinessException(ErrorCode.PARAM_INVALID, "流转说明最长 " + MAX_NOTE_LENGTH + " 个字符");
}
```

**新增的 3 个回归测试**（对应 LOW-01）：

| 测试类 | 用例 | 验什么 |
|---|---|---|
| `TaskPageSearchTest` | `search_keywordWildcardsAreLiteral` | `keyword=%` 只匹配标题含 `%` 的那 1 条（不再匹配全部 11 条）；`keyword=_` 匹配 0 条；`keyword=100%` 能正常搜到 |
| `CommentJoinQueryTest` | `join_keywordWildcardsAreLiteral` | 三表 JOIN 里 `%`、`_` 匹配 0 条；正常关键字“联调”仍匹配 2 条（转义没伤到正常查询） |
| `ProjectApiTest` | `page_keywordWildcardIsLiteral` | 项目分页 `%` 匹配 0 条；“100%”能搜到 |

## 6. 改完运行测试（验证）

| 时点 | 命令 | 结果 |
|---|---|---|
| 改动前 | `mvn test` | 74 / 74 通过 |
| 改动后 | `mvn test` | **77 / 77 通过**（11 个测试类，新增 3 个用例） |
| 反证 | 临时把 `LikeKeyword.escape` 改成原样返回（不转义），只跑新用例 | `search_keywordWildcardsAreLiteral` 变红：`expected:<1> but was:<11>` → 证明建议是真问题、测试真能拦住回归；已还原 |
| 冒烟 | `mvn -DskipTests package` → `java -jar target/task-api-0.4.0.jar` → `bash scripts/check-api.sh` | **29 / 29 通过** |
| 复审扫描 | 再跑一次 `scan_patterns.py` | 仍 13 条候选（全是上述误报），无新增 |

接口路径、状态码、错误码、返回结构均未变；唯一行为变化是 `keyword` 中的 `%`、`_`、`\` 按字面量匹配，并有上面 3 个用例锁定。

## 7. 结论

这份记录验收时只要核对三样东西：

1. **Skill 真的出了建议**：§1 的命令能复跑出 `Total candidates: 13`（§4 表格与它逐行对应）；§2-§3 的 MED/LOW 来自 `review-rules.md` 的五个维度。
2. **只采用了正确内容**：§3 19 条建议逐条有判定与理由，采纳 4 条，驳回 15 条（含 13 条误报的逐条理由）。
3. **改完真的跑了测试**：§6 的 77/77、29/29、反证变红、复审无新增，全部可现场重跑。
