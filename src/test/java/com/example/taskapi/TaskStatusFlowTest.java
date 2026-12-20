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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 状态机测试（第 4 周任务 2）：PATCH /api/tasks/{id}/status。
 *
 * <p>合法流转：TODO→DOING；DOING→TODO/DONE；DONE→DOING。
 * 非法流转要返回 409（code=40902），并且<b>状态不变、不写日志</b>；
 * 非法状态值（如 FINISHED）是参数校验问题，返回 400（code=40001）。
 */
@SpringBootTest
@AutoConfigureMockMvc
class TaskStatusFlowTest {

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

    @BeforeEach
    void setUp() {
        statusLogMapper.delete(new LambdaQueryWrapper<TaskStatusLog>());
        commentMapper.delete(new LambdaQueryWrapper<Comment>());
        taskMapper.delete(new LambdaQueryWrapper<Task>());
        projectMapper.delete(new LambdaQueryWrapper<Project>());

        Project project = new Project();
        project.setName("状态机测试项目");
        projectMapper.insert(project);

        Task task = new Task();
        task.setProjectId(project.getId());
        task.setTitle("走一遍状态机");
        task.setStatus("TODO");
        taskMapper.insert(task);
        taskId = task.getId();
    }

    @Test
    @DisplayName("TODO → DOING：200，返回本次流转日志（from/to/note/operator），状态与日志都落库")
    void todoToDoing_ok() throws Exception {
        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DOING","note":"开始开发","operator":"张三"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(0))
                .andExpect(jsonPath("$.data.id").isNumber())
                .andExpect(jsonPath("$.data.taskId").value(taskId.intValue()))
                .andExpect(jsonPath("$.data.fromStatus").value("TODO"))
                .andExpect(jsonPath("$.data.toStatus").value("DOING"))
                .andExpect(jsonPath("$.data.note").value("开始开发"))
                .andExpect(jsonPath("$.data.operator").value("张三"))
                .andExpect(jsonPath("$.data.createdAt").exists());

        assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo("DOING");
        assertThat(statusLogMapper.selectCount(null)).isEqualTo(1L);
    }

    @Test
    @DisplayName("完整生命周期 TODO→DOING→DONE→DOING：3 条日志，按时间倒序（最新在前），from/to 对得上")
    void fullLifecycle_logsNewestFirst() throws Exception {
        change("DOING", "开始开发", "张三");
        change("DONE", "验证通过", "张三");
        change("DOING", "发现问题重新打开", "李四");

        mvc.perform(get("/api/tasks/" + taskId + "/status-logs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(3))
                .andExpect(jsonPath("$.data[0].fromStatus").value("DONE"))
                .andExpect(jsonPath("$.data[0].toStatus").value("DOING"))
                .andExpect(jsonPath("$.data[0].operator").value("李四"))
                .andExpect(jsonPath("$.data[1].fromStatus").value("DOING"))
                .andExpect(jsonPath("$.data[1].toStatus").value("DONE"))
                .andExpect(jsonPath("$.data[2].fromStatus").value("TODO"))
                .andExpect(jsonPath("$.data[2].toStatus").value("DOING"));

        assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo("DOING");
    }

    @Test
    @DisplayName("DOING → TODO：允许暂停回到待办")
    void doingToTodo_allowed() throws Exception {
        change("DOING", null, null);

        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"TODO"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fromStatus").value("DOING"))
                .andExpect(jsonPath("$.data.toStatus").value("TODO"));

        assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo("TODO");
        assertThat(statusLogMapper.selectCount(null)).isEqualTo(2L);
    }

    @Test
    @DisplayName("TODO → DONE：跳步，409 code=40902，状态仍是 TODO，且不写日志")
    void todoToDone_illegal() throws Exception {
        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DONE"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902))
                .andExpect(jsonPath("$.message", containsString("不允许从 TODO 变为 DONE")));

        assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo("TODO");
        assertThat(statusLogMapper.selectCount(null)).isZero();
    }

    @Test
    @DisplayName("DONE → TODO：不允许直接退回，409 code=40902，状态与日志都不动")
    void doneToTodo_illegal() throws Exception {
        setStatusDirectly("DONE");

        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"TODO"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902));

        assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo("DONE");
        assertThat(statusLogMapper.selectCount(null)).isZero();
    }

    @Test
    @DisplayName("原状态不变（TODO → TODO）：409 code=40902，提示无需变更")
    void sameStatus_illegal() throws Exception {
        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"TODO"}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(40902))
                .andExpect(jsonPath("$.message", containsString("无需变更")));

        assertThat(statusLogMapper.selectCount(null)).isZero();
    }

    @Test
    @DisplayName("非法状态值 FINISHED：400 code=40001（自定义校验器拦截，不进 Service）")
    void invalidStatusValue_400() throws Exception {
        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"FINISHED"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message", containsString("任务状态只能是")));

        assertThat(statusLogMapper.selectCount(null)).isZero();
    }

    @Test
    @DisplayName("缺少 status：400 code=40001")
    void blankStatus_400() throws Exception {
        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"note":"没写目标状态"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message", containsString("目标状态不能为空")));
    }

    @Test
    @DisplayName("operator 超 30 个字符：400 code=40001")
    void operatorTooLong_400() throws Exception {
        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DOING\",\"operator\":\"" + "人".repeat(31) + "\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001));
    }

    @Test
    @DisplayName("任务不存在：404 code=40401")
    void taskNotFound_404() throws Exception {
        mvc.perform(patch("/api/tasks/999999/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DOING"}
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));

        mvc.perform(get("/api/tasks/999999/status-logs"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(40401));
    }

    @Test
    @DisplayName("不传 operator / note：operator 默认 system，note 为 null")
    void defaultsApplied() throws Exception {
        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"status":"DOING"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.operator").value("system"));

        TaskStatusLog log = statusLogMapper.selectOne(
                new LambdaQueryWrapper<TaskStatusLog>().eq(TaskStatusLog::getTaskId, taskId));
        assertThat(log.getOperator()).isEqualTo("system");
        assertThat(log.getNote()).isNull();
    }

    private void change(String status, String note, String operator) throws Exception {
        StringBuilder json = new StringBuilder("{\"status\":\"").append(status).append("\"");
        if (note != null) {
            json.append(",\"note\":\"").append(note).append("\"");
        }
        if (operator != null) {
            json.append(",\"operator\":\"").append(operator).append("\"");
        }
        json.append("}");

        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.toString()))
                .andExpect(status().isOk());
    }

    private void setStatusDirectly(String status) {
        Task update = new Task();
        update.setId(taskId);
        update.setStatus(status);
        taskMapper.updateById(update);
    }
}
