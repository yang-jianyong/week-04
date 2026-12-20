package com.example.taskapi.controller;

import com.example.taskapi.common.ApiResponse;
import com.example.taskapi.dto.CommentCreateRequest;
import com.example.taskapi.dto.CommentResponse;
import com.example.taskapi.dto.CommentView;
import com.example.taskapi.dto.PageResult;
import com.example.taskapi.service.CommentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 评论接口层（第 4 周新增的第三个模块）。
 *
 * <p>路由按资源层级设计：
 * <ul>
 *   <li>{@code /api/tasks/{taskId}/comments} —— 评论是任务的子资源，增/查都挂在任务下面</li>
 *   <li>{@code /api/comments} —— 跨任务的全局评论列表（三表 JOIN，带任务标题和项目名）</li>
 * </ul>
 */
@Tag(name = "评论管理", description = "任务的评论：新增、按任务分页查询、全局关联查询、删除")
@Validated
@RestController
@RequestMapping("/api")
public class CommentController {

    private final CommentService commentService;

    public CommentController(CommentService commentService) {
        this.commentService = commentService;
    }

    @Operation(summary = "给任务新增评论", description = "任务不存在返回 404；content 与 author 必填")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "创建成功"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "参数校验失败"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "任务不存在")
    })
    @PostMapping("/tasks/{taskId}/comments")
    public ResponseEntity<ApiResponse<CommentResponse>> create(
            @Parameter(description = "任务 ID", example = "1") @PathVariable Long taskId,
            @Valid @RequestBody CommentCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok(commentService.create(taskId, request)));
    }

    @Operation(summary = "查询任务下的评论", description = "按内容关键字过滤，分页；任务不存在返回 404")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "查询成功"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "任务不存在")
    })
    @GetMapping("/tasks/{taskId}/comments")
    public ApiResponse<PageResult<CommentResponse>> pageByTask(
            @Parameter(description = "任务 ID", example = "1") @PathVariable Long taskId,
            @Parameter(description = "页码，从 1 开始") @RequestParam(defaultValue = "1") @Min(1) long page,
            @Parameter(description = "每页条数，1-100") @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size,
            @Parameter(description = "评论内容关键字") @RequestParam(required = false) String keyword) {
        return ApiResponse.ok(commentService.pageByTask(taskId, page, size, keyword));
    }

    @Operation(summary = "全局评论列表（三表关联查询）",
            description = "每条评论带出所属任务标题/状态与项目名称；可按关键字（评论内容或任务标题）、任务、项目筛选")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "查询成功"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "指定的任务或项目不存在")
    })
    @GetMapping("/comments")
    public ApiResponse<PageResult<CommentView>> pageAll(
            @Parameter(description = "页码，从 1 开始") @RequestParam(defaultValue = "1") @Min(1) long page,
            @Parameter(description = "每页条数，1-100") @RequestParam(defaultValue = "10") @Min(1) @Max(100) long size,
            @Parameter(description = "关键字：匹配评论内容或任务标题") @RequestParam(required = false) String keyword,
            @Parameter(description = "任务 ID") @RequestParam(required = false) Long taskId,
            @Parameter(description = "项目 ID") @RequestParam(required = false) Long projectId) {
        return ApiResponse.ok(commentService.pageViews(page, size, keyword, taskId, projectId));
    }

    @Operation(summary = "删除评论")
    @ApiResponses({
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204", description = "删除成功，无返回体"),
            @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "评论不存在")
    })
    @DeleteMapping("/comments/{id}")
    public ResponseEntity<Void> delete(
            @Parameter(description = "评论 ID", example = "1") @PathVariable Long id) {
        commentService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
