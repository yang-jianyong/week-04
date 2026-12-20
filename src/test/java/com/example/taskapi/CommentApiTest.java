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
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 评论模块接口测试（第 4 周）：新增、参数校验、按任务分页查询、关键字筛选、任务隔离、删除。
 *
 * <p>注意 @BeforeEach 把四张表都清掉（日志 → 评论 → 任务 → 项目）：
 * 先删子表再删父表。照抄第 3 周只清两张表会留下孤儿评论，
 * 导致下一轮断言"评论总数"时多出几行。
 */
@SpringBootTest
@AutoConfigureMockMvc
class CommentApiTest {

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

    private Long taskId;
    private Long otherTaskId;

    @BeforeEach
    void setUp() {
        statusLogMapper.delete(new LambdaQueryWrapper<TaskStatusLog>());
        commentMapper.delete(new LambdaQueryWrapper<Comment>());
        taskMapper.delete(new LambdaQueryWrapper<Task>());
        projectMapper.delete(new LambdaQueryWrapper<Project>());

        Project project = new Project();
        project.setName("评论测试项目");
        projectMapper.insert(project);

        taskId = insertTask(project.getId(), "任务甲");
        otherTaskId = insertTask(project.getId(), "任务乙");
    }

    @Test
    @DisplayName("新增评论：201，content/author 去首尾空格，id 与时间自动回填")
    void create_ok() throws Exception {
        mvc.perform(post("/api/tasks/" + taskId + "/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"  第一条评论  ","author":" 张三 "}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.taskId").value(taskId.intValue()))
                .andExpect(jsonPath("$.data.content").value("第一条评论"))
                .andExpect(jsonPath("$.data.author").value("张三"))
                .andExpect(jsonPath("$.data.createdAt").exists());

        assertThat(commentMapper.selectCount(null)).isEqualTo(1L);
    }

    @Test
    @DisplayName("新增评论：任务不存在 → 404，code=40401，不产生孤儿评论")
    void create_taskNotFound() throws Exception {
        mvc.perform(post("/api/tasks/999999/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"孤儿评论","author":"张三"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        assertThat(commentMapper.selectCount(null)).isZero();
    }

    @Test
    @DisplayName("新增评论：content 为空白 → 400，code=40001")
    void create_blankContent() throws Exception {
        mvc.perform(post("/api/tasks/" + taskId + "/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"   ","author":"张三"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message", containsString("评论内容不能为空")));
    }

    @Test
    @DisplayName("新增评论：author 为空白 → 400")
    void create_blankAuthor() throws Exception {
        mvc.perform(post("/api/tasks/" + taskId + "/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"content":"内容没问题","author":"  "}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message", containsString("评论人不能为空")));
    }

    @Test
    @DisplayName("新增评论：content 超 500 或 author 超 30 → 400（DTO 上限与表结构一致）")
    void create_tooLong() throws Exception {
        mvc.perform(post("/api/tasks/" + taskId + "/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"" + "评".repeat(501) + "\",\"author\":\"张三\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));

        mvc.perform(post("/api/tasks/" + taskId + "/comments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"内容\",\"author\":\"" + "名".repeat(31) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message", containsString("评论人最长 30 个字符")));
    }

    @Test
    @DisplayName("按任务查评论：分页正确（12 条，size=5 → 第 1 页 5 条 / 第 3 页 2 条），新的在前，total 不变")
    void listByTask_paginatedAndNewestFirst() throws Exception {
        for (int i = 1; i <= 12; i++) {
            insertComment(taskId, "评论" + i, "张三");
        }

        mvc.perform(get("/api/tasks/" + taskId + "/comments").param("page", "1").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(12))
                .andExpect(jsonPath("$.data.records.length()").value(5))
                .andExpect(jsonPath("$.data.records[0].content").value("评论12"));

        mvc.perform(get("/api/tasks/" + taskId + "/comments").param("page", "3").param("size", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(12))
                .andExpect(jsonPath("$.data.records.length()").value(2))
                .andExpect(jsonPath("$.data.records[1].content").value("评论1"));
    }

    @Test
    @DisplayName("按任务查评论：keyword 只筛内容，total 跟着变")
    void listByTask_keywordFilters() throws Exception {
        insertComment(taskId, "接口联调完成", "张三");
        insertComment(taskId, "联调通过", "李四");
        insertComment(taskId, "等待评审", "王五");
        insertComment(taskId, "已合并", "赵六");

        mvc.perform(get("/api/tasks/" + taskId + "/comments")
                        .param("keyword", "联调")
                        .param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(2));
    }

    @Test
    @DisplayName("按任务查评论：不串任务——只返回当前任务的评论")
    void listByTask_isolated() throws Exception {
        insertComment(taskId, "甲的评论", "张三");
        insertComment(otherTaskId, "乙的评论", "李四");

        mvc.perform(get("/api/tasks/" + taskId + "/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].content").value("甲的评论"));
    }

    @Test
    @DisplayName("按任务查评论：任务不存在 → 404，code=40401")
    void listByTask_taskNotFound() throws Exception {
        mvc.perform(get("/api/tasks/999999/comments"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    @DisplayName("删除评论：204 且库里真的没了，再删一次 → 404，code=40404")
    void delete_okThenNotFound() throws Exception {
        Long commentId = insertComment(taskId, "待删除", "张三");

        mvc.perform(delete("/api/comments/" + commentId))
                .andExpect(status().isNoContent());

        assertThat(commentMapper.selectById(commentId)).isNull();

        mvc.perform(delete("/api/comments/" + commentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40404));
    }

    @Test
    @DisplayName("删除评论：id 不存在 → 404，code=40404")
    void delete_notFound() throws Exception {
        mvc.perform(delete("/api/comments/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40404));
    }

    private Long insertTask(Long projectId, String title) {
        Task task = new Task();
        task.setProjectId(projectId);
        task.setTitle(title);
        task.setStatus("TODO");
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
