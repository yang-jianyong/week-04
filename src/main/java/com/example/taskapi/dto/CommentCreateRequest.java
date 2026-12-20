package com.example.taskapi.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 新增评论的入参（第 4 周新增）。
 *
 * <p>约束和表结构对齐：content 最多 500、author 最多 30，
 * 与 V2 迁移脚本里的 VARCHAR(500) / VARCHAR(30) 一致——
 * 校验与列长度一致，才能保证"校验通过就能落库"。
 */
@Schema(description = "新增评论请求")
public record CommentCreateRequest(

        @Schema(description = "评论内容", example = "接口已经联调完成", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "评论内容不能为空")
        @Size(max = 500, message = "评论内容最长 500 个字符")
        String content,

        @Schema(description = "评论人", example = "张三", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "评论人不能为空")
        @Size(max = 30, message = "评论人最长 30 个字符")
        String author
) {
}
