package com.example.taskapi.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 评论关联视图：评论 + 它所属任务 + 任务所属项目（GET /api/comments 的返回元素）。
 *
 * <p>为什么这里是普通类（无参构造 + getter/setter），而不是别处那种 record：
 * 这个对象不是 Controller 手工 new 出来的，而是 MyBatis 把 JOIN 查询的结果集
 * 按"列名 → 属性名"反射填充进来的。用 setter 填充是最稳的方式；
 * record 靠构造参数名匹配，依赖编译参数（-parameters），换构建方式容易踩坑。
 * 入参/手工组装的出参继续用 record。
 */
@Schema(description = "评论关联视图（含任务与项目信息）")
public class CommentView {

    @Schema(description = "评论 ID", example = "1")
    private Long id;

    @Schema(description = "所属任务 ID", example = "1")
    private Long taskId;

    @Schema(description = "任务标题（JOIN task）", example = "写周报")
    private String taskTitle;

    @Schema(description = "任务状态（JOIN task）", example = "DOING")
    private String taskStatus;

    @Schema(description = "所属项目 ID（JOIN task → project）", example = "1")
    private Long projectId;

    @Schema(description = "项目名称（JOIN project）", example = "Java 学习计划")
    private String projectName;

    @Schema(description = "评论内容", example = "接口已经联调完成")
    private String content;

    @Schema(description = "评论人", example = "张三")
    private String author;

    @Schema(description = "创建时间", example = "2026-12-20T14:50:00")
    private LocalDateTime createdAt;

    public CommentView() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
    }

    public String getTaskTitle() {
        return taskTitle;
    }

    public void setTaskTitle(String taskTitle) {
        this.taskTitle = taskTitle;
    }

    public String getTaskStatus() {
        return taskStatus;
    }

    public void setTaskStatus(String taskStatus) {
        this.taskStatus = taskStatus;
    }

    public Long getProjectId() {
        return projectId;
    }

    public void setProjectId(Long projectId) {
        this.projectId = projectId;
    }

    public String getProjectName() {
        return projectName;
    }

    public void setProjectName(String projectName) {
        this.projectName = projectName;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getAuthor() {
        return author;
    }

    public void setAuthor(String author) {
        this.author = author;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
