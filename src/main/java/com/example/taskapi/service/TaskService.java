package com.example.taskapi.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.taskapi.common.BusinessException;
import com.example.taskapi.common.ErrorCode;
import com.example.taskapi.common.LikeKeyword;
import com.example.taskapi.common.TaskStatus;
import com.example.taskapi.dto.PageResult;
import com.example.taskapi.dto.TaskCreateRequest;
import com.example.taskapi.dto.TaskResponse;
import com.example.taskapi.dto.TaskStatusChangeRequest;
import com.example.taskapi.dto.TaskStatusLogResponse;
import com.example.taskapi.dto.TaskUpdateRequest;
import com.example.taskapi.mapper.CommentMapper;
import com.example.taskapi.mapper.ProjectMapper;
import com.example.taskapi.mapper.TaskMapper;
import com.example.taskapi.mapper.TaskStatusLogMapper;
import com.example.taskapi.model.Comment;
import com.example.taskapi.model.Task;
import com.example.taskapi.model.TaskStatusLog;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 任务业务层（第 4 周：在 CRUD 之上加了状态机 + 流转日志 + 级联删除）。
 *
 * <p>第 4 周新增的两块：
 * <ul>
     *   <li><b>状态流转</b>：PUT /api/tasks/{id} 不再接受 status，状态只能走 PATCH /api/tasks/{id}/status，
     *       按 {@link TaskStatus#canTransitionTo} 的规则校验，并在同一事务里写 task_status_log</li>
 *   <li><b>级联删除</b>：删任务时把它的评论和流转日志一起删；
 *       删项目时由 ProjectService 把项目下所有任务的评论/日志一起删</li>
 * </ul>
 */
@Service
public class TaskService {

    private static final String DEFAULT_STATUS = TaskStatus.TODO.name();

    /** 流转说明的最大长度，与 task_status_log.note VARCHAR(200) 对齐（代码审查采纳项：提取魔法数字） */
    static final int MAX_NOTE_LENGTH = 200;

    private final TaskMapper taskMapper;
    private final ProjectMapper projectMapper;
    private final CommentMapper commentMapper;
    private final TaskStatusLogMapper statusLogMapper;

    public TaskService(TaskMapper taskMapper, ProjectMapper projectMapper,
                       CommentMapper commentMapper, TaskStatusLogMapper statusLogMapper) {
        this.taskMapper = taskMapper;
        this.projectMapper = projectMapper;
        this.commentMapper = commentMapper;
        this.statusLogMapper = statusLogMapper;
    }

    public TaskResponse create(TaskCreateRequest request) {
        // 任务必须挂在存在的项目下：先查父，再插子
        requireProject(request.projectId());

        Task entity = new Task();
        entity.setProjectId(request.projectId());
        entity.setTitle(request.title().trim());
        entity.setDescription(request.description());
        entity.setStatus(DEFAULT_STATUS);

        taskMapper.insert(entity);   // 这一步之后 entity.getId() 已有值（自增回填）
        return toResponse(entity);
    }

    /**
     * 分页 + 条件查询。
     *
     * <p>Wrapper 的第一个参数是"条件是否生效"的开关：
     * 传 false 时这段条件不会拼进 SQL，这正是动态查询的标准写法。
     */
    public PageResult<TaskResponse> page(long current, long size,
                                         String status, Long projectId, String keyword) {
        return queryPage(current, size, status, projectId, keyword);
    }

    /**
     * 查某个项目下的任务列表（项目详情页的"任务清单"）。
     *
     * <p>先校验项目存在，再查任务：项目不存在要返回 404，
     * 不能返回一个空列表 —— 那会让调用方误以为"项目在，只是还没建任务"。
     */
    public PageResult<TaskResponse> pageByProject(Long projectId, long current, long size, String status) {
        requireProject(projectId);
        return queryPage(current, size, status, projectId, null);
    }

    /** 分页查询的唯一实现：上面两个方法只是入口不同，拼条件、算 total 的逻辑只有这一份 */
    private PageResult<TaskResponse> queryPage(long current, long size,
                                               String status, Long projectId, String keyword) {
        Page<Task> page = new Page<>(current, size);

        // 关键字先 trim 判空，再转义 LIKE 通配符（%，_，\），否则 % 会匹配全部
        String kw = keyword == null || keyword.isBlank() ? null : LikeKeyword.escape(keyword.trim());
        LambdaQueryWrapper<Task> wrapper = new LambdaQueryWrapper<Task>()
                .eq(status != null && !status.isBlank(), Task::getStatus, status)
                .eq(projectId != null, Task::getProjectId, projectId)
                .like(kw != null, Task::getTitle, kw)
                .orderByDesc(Task::getId);

        Page<Task> result = taskMapper.selectPage(page, wrapper);
        var records = result.getRecords().stream().map(TaskService::toResponse).toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    public TaskResponse find(Long id) {
        return toResponse(requireTask(id));
    }

    /**
     * 部分更新：只改标题和描述。
     *
     * <p>status 在第 4 周被移出这个接口——它有了流转规则和日志，只能走 changeStatus。
     */
    public TaskResponse update(Long id, TaskUpdateRequest request) {
        // 先把要改的字段装进实体，只 set 客户端真的传了的字段
        Task entity = new Task();
        entity.setId(id);
        if (request.title() != null) {
            entity.setTitle(request.title().trim());
        }
        if (request.description() != null) {
            entity.setDescription(request.description());
        }

        // null 字段不会出现在 SET 里；updatedAt 由 MyMetaObjectHandler 自动刷新
        int rows = taskMapper.updateById(entity);
        if (rows == 0) {
            throw notFound(id);
        }
        return toResponse(requireTask(id));
    }

    /**
     * 第 4 周的状态变更：状态机 + 流转日志，两次写库在一个事务里。
     *
     * <p>顺序是故意这么排的：
     * <ol>
     *   <li>按状态机校验（非法流转直接 409，不写库）</li>
     *   <li>条件更新 task 表：{@code WHERE id = ? AND status = 原状态}。
     *       这是乐观守卫——两个人同时点"开始"，只有一个人能成功，另一个 rows=0 得到 409</li>
     *   <li>校验备注长度（<b>故意放在更新之后</b>）：超长就抛异常。
     *       有 @Transactional 时这次更新被回滚，状态保持原样；
     *       去掉注解再跑同一批测试就会变红——这就是本周的"事务异常回滚"证据</li>
     *   <li>写流转日志 task_status_log</li>
     * </ol>
     */
    @Transactional(rollbackFor = Exception.class)
    public TaskStatusLogResponse changeStatus(Long taskId, TaskStatusChangeRequest request) {
        Task task = requireTask(taskId);
        String from = task.getStatus();
        String to = request.status();

        // 目标状态的合法性已由 @ValidTaskStatus 拦过；这里再转枚举，规则只读 TaskStatus 一处
        TaskStatus fromStatus = TaskStatus.from(from)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_STATUS_ILLEGAL,
                        "任务当前状态异常：" + from));
        TaskStatus toStatus = TaskStatus.from(to)
                .orElseThrow(() -> new BusinessException(ErrorCode.PARAM_INVALID,
                        "任务状态只能是 TODO、DOING 或 DONE"));

        if (fromStatus == toStatus) {
            throw new BusinessException(ErrorCode.TASK_STATUS_ILLEGAL, "任务已是 " + to + " 状态，无需变更");
        }
        if (!fromStatus.canTransitionTo(toStatus)) {
            throw new BusinessException(ErrorCode.TASK_STATUS_ILLEGAL,
                    "不允许从 " + from + " 变为 " + to);
        }

        // 条件更新：把"当前状态"也写进 WHERE，防止并发覆盖（乐观锁思想，不引入版本号字段）
        int rows = taskMapper.update(null, new LambdaUpdateWrapper<Task>()
                .eq(Task::getId, taskId)
                .eq(Task::getStatus, from)
                .set(Task::getStatus, to)
                .set(Task::getUpdatedAt, LocalDateTime.now()));
        if (rows == 0) {
            throw new BusinessException(ErrorCode.TASK_STATUS_ILLEGAL, "任务状态已被他人修改，请刷新后重试");
        }

        // 第 2 步的规则校验：故意放在写库之后，让"中途失败"真实发生（事务演示点）
        String note = request.note();
        if (note != null && note.length() > MAX_NOTE_LENGTH) {
            throw new BusinessException(ErrorCode.PARAM_INVALID, "流转说明最长 " + MAX_NOTE_LENGTH + " 个字符");
        }

        TaskStatusLog log = new TaskStatusLog();
        log.setTaskId(taskId);
        log.setFromStatus(from);
        log.setToStatus(to);
        log.setNote(note == null || note.isBlank() ? null : note.trim());
        log.setOperator(request.operator() == null || request.operator().isBlank()
                ? "system" : request.operator().trim());
        statusLogMapper.insert(log);

        return toLogResponse(log);
    }

    /** 某个任务的状态流转历史：新的在前 */
    public List<TaskStatusLogResponse> statusLogs(Long taskId) {
        requireTask(taskId);
        return statusLogMapper.selectList(new LambdaQueryWrapper<TaskStatusLog>()
                        .eq(TaskStatusLog::getTaskId, taskId)
                        .orderByDesc(TaskStatusLog::getId))
                .stream()
                .map(TaskService::toLogResponse)
                .toList();
    }

    /**
     * 删除任务：任务下的评论、流转日志、任务本身三条删除在同一事务里。
     *
     * <p>没有数据库外键，级联靠这里的事务保证：任何一步失败，前面删掉的都会回滚。
     */
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        requireTask(id);
        commentMapper.delete(new LambdaQueryWrapper<Comment>().eq(Comment::getTaskId, id));
        statusLogMapper.delete(new LambdaQueryWrapper<TaskStatusLog>().eq(TaskStatusLog::getTaskId, id));
        taskMapper.deleteById(id);
    }

    private Task requireTask(Long id) {
        Task task = taskMapper.selectById(id);
        if (task == null) {
            throw notFound(id);
        }
        return task;
    }

    private void requireProject(Long projectId) {
        if (projectMapper.selectById(projectId) == null) {
            throw new BusinessException(ErrorCode.PROJECT_NOT_FOUND, "项目 " + projectId + " 不存在");
        }
    }

    private static BusinessException notFound(Long id) {
        return new BusinessException(ErrorCode.TASK_NOT_FOUND, "任务 " + id + " 不存在");
    }

    private static TaskResponse toResponse(Task task) {
        return new TaskResponse(task.getId(), task.getProjectId(), task.getTitle(),
                task.getDescription(), task.getStatus(), task.getCreatedAt(), task.getUpdatedAt());
    }

    private static TaskStatusLogResponse toLogResponse(TaskStatusLog log) {
        return new TaskStatusLogResponse(log.getId(), log.getTaskId(), log.getFromStatus(),
                log.getToStatus(), log.getNote(), log.getOperator(), log.getCreatedAt());
    }
}
