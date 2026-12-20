package com.example.taskapi;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.taskapi.common.BusinessException;
import com.example.taskapi.common.ErrorCode;
import com.example.taskapi.dto.TaskStatusChangeRequest;
import com.example.taskapi.dto.TaskStatusLogResponse;
import com.example.taskapi.mapper.CommentMapper;
import com.example.taskapi.mapper.ProjectMapper;
import com.example.taskapi.mapper.TaskMapper;
import com.example.taskapi.mapper.TaskStatusLogMapper;
import com.example.taskapi.model.Comment;
import com.example.taskapi.model.Project;
import com.example.taskapi.model.Task;
import com.example.taskapi.model.TaskStatusLog;
import com.example.taskapi.service.TaskService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 第 4 周的事务回滚测试：状态已改、日志写不进去时，状态必须一起回滚。
 *
 * <p>和 ProjectTxTest 一样，<b>这个类上故意没有 @Transactional</b>：
 * 测试自己开外层事务的话，无论业务方法回滚没回滚，数据最后都会消失，断言永远绿。
 *
 * <p>失败是故意制造的：TaskStatusChangeRequest 的 note 不加 @Size，
 * 让"备注超过 200 字"的请求先完成 UPDATE task，再在写日志前抛异常。
 * 去掉 TaskService.changeStatus 上的 @Transactional，这两个回滚用例立即变红
 * （状态变成 DOING 且回不去），加上就绿——反证实验用的就是这一对用例。
 */
@SpringBootTest
@AutoConfigureMockMvc
class TaskStatusTxTest {

    @Autowired
    private TaskService taskService;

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
        project.setName("事务测试项目");
        projectMapper.insert(project);

        Task task = new Task();
        task.setProjectId(project.getId());
        task.setTitle("事务回滚用任务");
        task.setStatus("TODO");
        taskMapper.insert(task);
        taskId = task.getId();
    }

    @Test
    @DisplayName("事务回滚（Service 层）：备注 201 字 → 更新状态后抛异常 → 状态回到 TODO，日志 0 条")
    void changeStatus_tooLongNote_rollsBackStatus() {
        String longNote = "超".repeat(201);

        assertThatThrownBy(() -> taskService.changeStatus(taskId,
                new TaskStatusChangeRequest("DOING", longNote, "张三")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.PARAM_INVALID));

        // 关键断言：UPDATE 已经执行过，但没有 @Transactional 这里就会是 DOING
        assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo("TODO");
        assertThat(statusLogMapper.selectCount(null)).isZero();
    }

    @Test
    @DisplayName("事务回滚（HTTP 层）：PATCH 备注 201 字 → 400 code=40001，接口调用后状态与日志同样回滚")
    void changeStatus_throughHttp_tooLongNote_rollsBack() throws Exception {
        String longNote = "超".repeat(201);

        mvc.perform(patch("/api/tasks/" + taskId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"DOING\",\"note\":\"" + longNote + "\",\"operator\":\"张三\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(40001))
                .andExpect(jsonPath("$.message").value("流转说明最长 200 个字符"));

        assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo("TODO");
        assertThat(statusLogMapper.selectCount(null)).isZero();
    }

    @Test
    @DisplayName("事务正常路径：TODO→DOING 成功 → 状态已改 + 日志 1 条，两条写都提交")
    void changeStatus_ok_commitsBoth() {
        TaskStatusLogResponse log = taskService.changeStatus(taskId,
                new TaskStatusChangeRequest("DOING", "开始开发", "张三"));

        assertThat(log.id()).isNotNull();
        assertThat(log.fromStatus()).isEqualTo("TODO");
        assertThat(log.toStatus()).isEqualTo("DOING");
        assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo("DOING");
        assertThat(statusLogMapper.selectCount(null)).isEqualTo(1L);
    }

    @Test
    @DisplayName("合法流转失败时也不该留日志：TODO→DONE 被规则拦住后，日志仍是 0")
    void illegalTransition_writesNothing() {
        assertThatThrownBy(() -> taskService.changeStatus(taskId,
                new TaskStatusChangeRequest("DONE", "直接完成", "张三")))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TASK_STATUS_ILLEGAL));

        assertThat(taskMapper.selectById(taskId).getStatus()).isEqualTo("TODO");
        assertThat(statusLogMapper.selectCount(null)).isZero();
    }
}
