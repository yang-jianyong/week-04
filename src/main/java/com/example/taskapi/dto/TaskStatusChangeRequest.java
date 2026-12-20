package com.example.taskapi.dto;

import com.example.taskapi.validation.ValidTaskStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 状态流转请求（PATCH /api/tasks/{id}/status）。
 *
 * <p>为什么第 4 周要单独给状态变更开一个接口，而不是继续用 PUT /api/tasks/{id}：
 * 状态不是普通字段，它有流转规则（TODO → DOING → DONE，可回退），
 * 还要留审计日志。这些逻辑塞进"部分更新"里会又乱又容易绕过。
 * 所以 PUT 不再接受 status（见 TaskUpdateRequest 的说明），
 * 状态只能走这个接口，规则和日志就都只有一处。
 *
 * <p>注意 note 故意<b>没有</b> @Size：
 * 它的长度校验放在 Service 写库之后（见 TaskService.changeStatus），
 * 用来演示"状态已改、日志写不进去 → 状态一起回滚"的事务场景。
 * 如果在这里用 @Size 拦掉，请求根本进不了 Service，事务也就无从验证。
 */
@Schema(description = "任务状态流转请求")
public record TaskStatusChangeRequest(

        @Schema(description = "目标状态", example = "DOING",
                allowableValues = {"TODO", "DOING", "DONE"}, requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "目标状态不能为空")
        @ValidTaskStatus
        String status,

        @Schema(description = "流转说明，最多 200 个字符，可不传", example = "开始开发")
        String note,

        @Schema(description = "操作人，可不传；默认 system", example = "张三")
        @Size(max = 30, message = "操作人最长 30 个字符")
        String operator
) {
}
