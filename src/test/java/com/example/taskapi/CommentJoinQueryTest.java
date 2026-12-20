package com.example.taskapi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.taskapi.mapper.CommentMapper;
import com.example.taskapi.mapper.ProjectMapper;
import com.example.taskapi.mapper.TaskMapper;
import com.example.taskapi.mapper.TaskStatusLogMapper;
import com.example.taskapi.model.Comment;
import com.example.taskapi.model.Project;
import com.example.taskapi.model.Task;
import com.example.taskapi.model.TaskStatusLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 关联查询测试（第 4 周任务 2）：评论 → 任务 → 项目 三表 JOIN，以及项目概览的跨表统计。
 *
 * <p>固定数据：
 * <pre>
 * 项目甲 ── 任务甲(DOING) ── 评论「联调完成-甲」(张三)、评论「等待评审-甲」(李四)
 * 项目乙 ── 任务乙(TODO)  ── 评论「联调完成-乙」(王五)
 * </pre>
 */
@SpringBootTest
@AutoConfigureMockMvc
class CommentJoinQueryTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ProjectMapper projectMapper;

    @Autowired
    private TaskMapper taskMapper;

    @Autowired
    private CommentMapper commentMapper;

    @Autowired
    private TaskStatusLogMapper statusLogMapper;

    private Long projectA;
    private Long projectB;
    private Long taskA;
    private Long taskB;

    @BeforeEach
    void setUp() {
        statusLogMapper.delete(new LambdaQueryWrapper<TaskStatusLog>());
        commentMapper.delete(new LambdaQueryWrapper<Comment>());
        taskMapper.delete(new LambdaQueryWrapper<Task>());
        projectMapper.delete(new LambdaQueryWrapper<Project>());

        projectA = insertProject("项目甲", "关联查询用");
        projectB = insertProject("项目乙", "关联查询用");
        taskA = insertTask(projectA, "任务甲", "DOING");
        taskB = insertTask(projectB, "任务乙", "TODO");

        insertComment(taskA, "联调完成-甲", "张三");
        insertComment(taskA, "等待评审-甲", "李四");
        insertComment(taskB, "联调完成-乙", "王五");
    }

    @Test
    @DisplayName("三表 JOIN：每条评论带出任务标题、任务状态、项目 id、项目名称")
    void join_returnsTaskAndProjectFields() throws Exception {
        mvc.perform(get("/api/comments").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.records[0].content").value("联调完成-乙"))
                .andExpect(jsonPath("$.data.records[0].taskTitle").value("任务乙"))
                .andExpect(jsonPath("$.data.records[0].taskStatus").value("TODO"))
                .andExpect(jsonPath("$.data.records[0].projectId").value(projectB.intValue()))
                .andExpect(jsonPath("$.data.records[0].projectName").value("项目乙"))
                .andExpect(jsonPath("$.data.records[0].author").value("王五"))
                .andExpect(jsonPath("$.data.records[0].createdAt").exists());
    }

    @Test
    @DisplayName("JOIN 筛选：projectId 只返回该项目下任务的评论；项目不存在 → 404，code=40403")
    void join_filterByProject() throws Exception {
        mvc.perform(get("/api/comments")
                        .param("projectId", String.valueOf(projectA))
                        .param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2))
                .andExpect(jsonPath("$.data.records[*].projectName")
                        .value(org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is("项目甲"))));

        mvc.perform(get("/api/comments").param("projectId", "999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40403));
    }

    @Test
    @DisplayName("JOIN 筛选：taskId 只返回该任务的评论；任务不存在 → 404，code=40401")
    void join_filterByTask() throws Exception {
        mvc.perform(get("/api/comments")
                        .param("taskId", String.valueOf(taskB))
                        .param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].content").value("联调完成-乙"))
                .andExpect(jsonPath("$.data.records[0].taskTitle").value("任务乙"));

        mvc.perform(get("/api/comments").param("taskId", "999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    @DisplayName("JOIN 关键字：同时匹配评论内容（联调）和任务标题（任务乙），total 正确")
    void join_keywordMatchesContentOrTaskTitle() throws Exception {
        mvc.perform(get("/api/comments").param("keyword", "联调").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));

        mvc.perform(get("/api/comments").param("keyword", "任务乙").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].content").value("联调完成-乙"));

        mvc.perform(get("/api/comments").param("keyword", "评审").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].taskTitle").value("任务甲"));
    }

    @Test
    @DisplayName("JOIN 分页：total 恒为 3，size=2 时第 1 页 2 条、第 2 页 1 条")
    void join_paginates() throws Exception {
        mvc.perform(get("/api/comments").param("page", "1").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.records.length()").value(2));

        mvc.perform(get("/api/comments").param("page", "2").param("size", "2"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3))
                .andExpect(jsonPath("$.data.records.length()").value(1))
                .andExpect(jsonPath("$.data.records[0].content").value("联调完成-甲"));
    }

    @Test
    @DisplayName("项目概览：任务数与评论数跨表统计，新增任务/评论后数字跟着涨")
    void projectSummary_countsAcrossTables() throws Exception {
        mvc.perform(get("/api/projects/" + projectA + "/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.projectId").value(projectA.intValue()))
                .andExpect(jsonPath("$.data.name").value("项目甲"))
                .andExpect(jsonPath("$.data.taskCount").value(1))
                .andExpect(jsonPath("$.data.commentCount").value(2));

        // 再加一个任务和一条评论（挂在任务甲下）→ 任务数 2、评论数 3
        Long extraTask = insertTask(projectA, "任务丙", "TODO");
        insertComment(extraTask, "新增评论", "张三");

        mvc.perform(get("/api/projects/" + projectA + "/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taskCount").value(2))
                .andExpect(jsonPath("$.data.commentCount").value(3));

        // 项目乙不受影响
        mvc.perform(get("/api/projects/" + projectB + "/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.taskCount").value(1))
                .andExpect(jsonPath("$.data.commentCount").value(1));
    }

    @Test
    @DisplayName("项目概览：项目不存在 → 404，code=40403")
    void projectSummary_notFound() throws Exception {
        mvc.perform(get("/api/projects/999999/summary"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40403));
    }

    @Test
    @DisplayName("JOIN 关键字：% 和 _ 是字面量，不会匹配全部（LIKE 转义）")
    void join_keywordWildcardsAreLiteral() throws Exception {
        // 没转义时 keyword=% 会命中全部 3 条；转义后它是普通字符，评论内容和任务标题里都没有
        mvc.perform(get("/api/comments").param("keyword", "%").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        mvc.perform(get("/api/comments").param("keyword", "_").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(0));

        // 正常关键字仍然能匹配，防止转义影响正常查询
        mvc.perform(get("/api/comments").param("keyword", "联调").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
    }

    @Test
    @DisplayName("关联查询未漏数据：3 条评论都能在 JOIN 结果里找到对应任务")
    void join_noCommentLost() throws Exception {
        String body = mvc.perform(get("/api/comments").param("size", "100"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        // 每条记录都有 taskTitle 和 projectName，不存在 join 不上的孤儿评论
        assertThat(body)
                .contains("\"taskTitle\":\"任务甲\"")
                .contains("\"taskTitle\":\"任务乙\"")
                .contains("\"projectName\":\"项目甲\"")
                .contains("\"projectName\":\"项目乙\"");
    }

    private Long insertProject(String name, String description) {
        Project project = new Project();
        project.setName(name);
        project.setDescription(description);
        projectMapper.insert(project);
        return project.getId();
    }

    private Long insertTask(Long projectId, String title, String status) {
        Task task = new Task();
        task.setProjectId(projectId);
        task.setTitle(title);
        task.setStatus(status);
        taskMapper.insert(task);
        return task.getId();
    }

    private Long insertComment(Long taskId, String content, String author) {
        Comment comment = new Comment();
        comment.setTaskId(taskId);
        comment.setContent(content);
        comment.setAuthor(author);
        commentMapper.insert(comment);
        return comment.getId();
    }
}
