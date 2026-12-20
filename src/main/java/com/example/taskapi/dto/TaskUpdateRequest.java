package com.example.taskapi.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 修改任务的入参：所有字段都可空，传了才改（部分更新）。
 *
 * <p>注意：这里所有约束都声明在 OnUpdate 分组下。
 * 因为控制器上用 @Validated(OnUpdate.class) 触发校验时，
 * 默认组（Default）的约束不会生效——这是分组校验最常见的坑。
 *
 * <p><b>第 4 周变更：去掉了 status 字段。</b>
 * 状态有了流转规则和审计日志，只能走 PATCH /api/tasks/{id}/status；
 * 如果这里还留着 status，调用方就能绕过状态机直接把 DONE 改成 TODO。
 * 老调用方若继续在这里传 status，会因为"未知字段"返回 400（见 application.yml 的
 * fail-on-unknown-properties），不会静默成功——静默忽略比报错更难排查。
 */
@Schema(description = "修改任务请求（只需传要改的字段；状态请用 PATCH /api/tasks/{id}/status）")
public record TaskUpdateRequest(

        @Schema(description = "任务标题", example = "写周报（改）")
        @Size(max = 50, groups = OnUpdate.class, message = "标题最长 50 个字符")
        @Pattern(regexp = "(?s).*\\S.*", groups = OnUpdate.class, message = "标题不能为空白")
        String title,

        @Schema(description = "任务描述", example = "周四前提交")
        @Size(max = 500, groups = OnUpdate.class, message = "描述最长 500 个字符")
        String description
) {
}
