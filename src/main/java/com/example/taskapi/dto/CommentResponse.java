package com.example.taskapi.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

/**
 * 评论出参（不带任务/项目信息，用于"查某个任务下的评论"）。
 * 需要任务标题、项目名称的关联信息时看 {@link CommentView}。
 */
@Schema(description = "评论响应")
public record CommentResponse(

        @Schema(description = "评论 ID", example = "1")
        Long id,

        @Schema(description = "所属任务 ID", example = "1")
        Long taskId,

        @Schema(description = "评论内容", example = "接口已经联调完成")
        String content,

        @Schema(description = "评论人", example = "张三")
        String author,

        @Schema(description = "创建时间", example = "2026-12-20T14:50:00")
        LocalDateTime createdAt,

        @Schema(description = "更新时间", example = "2026-12-20T14:50:00")
        LocalDateTime updatedAt
) {
}
