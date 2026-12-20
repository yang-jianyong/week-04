package com.example.taskapi.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 项目概览：项目本身 + 跨表统计（任务数、评论数）。
 *
 * <p>这是本周的第二个关联查询场景：评论数不能只查 task_comment 表，
 * 必须 JOIN task 才能限定到某个项目（见 CommentMapper.countByProjectId）。
 */
@Schema(description = "项目概览（含任务数、评论数统计）")
public record ProjectSummaryResponse(

        @Schema(description = "项目 ID", example = "1")
        Long projectId,

        @Schema(description = "项目名称", example = "Java 学习计划")
        String name,

        @Schema(description = "项目描述", example = "第 4 周练习用")
        String description,

        @Schema(description = "任务总数", example = "3")
        long taskCount,

        @Schema(description = "评论总数（跨 task_comment JOIN task 统计）", example = "5")
        long commentCount
) {
}
