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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 级联删除测试（第 4 周）：数据库没建外键，删项目 / 删任务时的级联全靠 Service 的 @Transactional。
 *
 * <p>固定数据：
 * <pre>
 * 项目甲 ── 任务甲（2 条评论 + 1 条状态日志）
 *        └─ 任务乙（1 条评论）
 * 项目乙 ── 任务丙（1 条评论）
 * </pre>
 */
@SpringBootTest
@AutoConfigureMockMvc
class CascadeDeleteTest {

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
    private Long taskC;

    @BeforeEach
    void setUp() throws Exception {
        statusLogMapper.delete(new LambdaQueryWrapper<TaskStatusLog>());
        commentMapper.delete(new LambdaQueryWrapper<Comment>());
        taskMapper.delete(new LambdaQueryWrapper<Task>());
        projectMapper.delete(new LambdaQueryWrapper<Project>());

        projectA = insertProject("项目甲");
        projectB = insertProject("项目乙");
        taskA = insertTask(projectA, "任务甲");
        taskB = insertTask(projectA, "任务乙");
        taskC = insertTask(projectB, "任务丙");

        insertComment(taskA, "甲的第一条评论", "张三");
        insertComment(taskA, "甲的第二条评论", "李四");
        insertComment(taskB, "乙的评论", "王五");
        insertComment(taskC, "丙的评论", "赵六");

        // 任务甲走一次状态流转，产生 1 条日志
        mvc.perform(patch("/api/tasks/" + taskA + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DOING\",\"operator\":\"张三\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("删除任务：级联删掉它自己的评论和状态日志，其它任务的评论不动")
    void deleteTask_cascadesItsCommentsAndLogs() throws Exception {
        mvc.perform(delete("/api/tasks/" + taskA))
                .andExpect(status().isNoContent());

        assertThat(taskMapper.selectById(taskA)).isNull();
        assertThat(commentMapper.selectCount(new LambdaQueryWrapper<Comment>()
                .eq(Comment::getTaskId, taskA))).isZero();
        assertThat(statusLogMapper.selectCount(new LambdaQueryWrapper<TaskStatusLog>()
                .eq(TaskStatusLog::getTaskId, taskA))).isZero();

        // 任务乙、任务丙的评论都还在；日志总共只剩 0 条（只有任务甲有日志）
        assertThat(commentMapper.selectCount(null)).isEqualTo(2L);
        assertThat(commentMapper.selectCount(new LambdaQueryWrapper<Comment>()
                .eq(Comment::getTaskId, taskB))).isEqualTo(1L);
        assertThat(commentMapper.selectCount(new LambdaQueryWrapper<Comment>()
                .eq(Comment::getTaskId, taskC))).isEqualTo(1L);
        assertThat(statusLogMapper.selectCount(null)).isZero();

        // 再删一次：已经不存在 → 404 code=40401
        mvc.perform(delete("/api/tasks/" + taskA))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    @DisplayName("删除项目：项目 → 任务 → 评论/日志 四张表一起清，另一个项目完全不受影响")
    void deleteProject_cascadesAll() throws Exception {
        mvc.perform(delete("/api/projects/" + projectA))
                .andExpect(status().isNoContent());

        assertThat(projectMapper.selectById(projectA)).isNull();
        assertThat(taskMapper.selectCount(new LambdaQueryWrapper<Task>()
                .eq(Task::getProjectId, projectA))).isZero();
        // 项目甲的两个任务（含评论与日志）都没了，只剩项目乙的任务丙 + 它的 1 条评论
        assertThat(taskMapper.selectCount(null)).isEqualTo(1L);
        assertThat(commentMapper.selectCount(null)).isEqualTo(1L);
        assertThat(commentMapper.selectCount(new LambdaQueryWrapper<Comment>()
                .eq(Comment::getTaskId, taskC))).isEqualTo(1L);
        assertThat(statusLogMapper.selectCount(null)).isZero();

        assertThat(projectMapper.selectById(projectB)).isNotNull();
        assertThat(taskMapper.selectById(taskC)).isNotNull();
    }

    @Test
    @DisplayName("删除没有任务的项目：不生成非法 IN ()，204 正常删除")
    void deleteProject_withoutTasks_ok() throws Exception {
        Long emptyProject = insertProject("空项目");

        mvc.perform(delete("/api/projects/" + emptyProject))
                .andExpect(status().isNoContent());

        assertThat(projectMapper.selectById(emptyProject)).isNull();
    }

    @Test
    @DisplayName("删除项目后评论也查不到了：JOIN 查询不会返回已删项目的孤儿评论")
    void deleteProject_joinQueryHasNoOrphans() throws Exception {
        // 项目甲原有：任务甲的 2 条 + 任务乙的 1 条 = 3 条评论
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/comments").param("projectId", String.valueOf(projectA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(3));

        mvc.perform(delete("/api/projects/" + projectA))
                .andExpect(status().isNoContent());

        // 项目甲已经不存在，再按它筛评论 → 404（不是返回空列表）
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/comments").param("projectId", String.valueOf(projectA)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40403));

        // 全局列表只剩项目乙的 1 条
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/comments").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].content").value("丙的评论"));
    }

    private Long insertProject(String name) {
        Project project = new Project();
        project.setName(name);
        projectMapper.insert(project);
        return project.getId();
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
