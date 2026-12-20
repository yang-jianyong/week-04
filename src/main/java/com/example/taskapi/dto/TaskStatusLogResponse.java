package com.example.taskapi.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 状态流转日志出参：一次 PATCH 成功后返回它，也可以按任务查历史（GET /api/tasks/{id}/status-logs）。
 */
@Schema(description = "任务状态流转日志")
public record TaskStatusLogResponse(

        @Schema(description = "日志 ID", example = "1")
        Long id,

        @Schema(description = "任务 ID", example = "1")
        Long taskId,

        @Schema(description = "变更前状态", example = "TODO")
        String fromStatus,

        @Schema(description = "变更后状态", example = "DOING")
        String toStatus,

        @Schema(description = "流转说明", example = "开始开发")
        String note,

        @Schema(description = "操作人", example = "张三")
        String operator,

        @Schema(description = "变更时间", example = "2026-12-20T15:00:00")
        LocalDateTime createdAt
) {
}
