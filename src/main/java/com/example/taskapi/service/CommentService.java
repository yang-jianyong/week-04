package com.example.taskapi.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.taskapi.common.BusinessException;
import com.example.taskapi.common.ErrorCode;
import com.example.taskapi.common.LikeKeyword;
import com.example.taskapi.dto.CommentCreateRequest;
import com.example.taskapi.dto.CommentResponse;
import com.example.taskapi.dto.CommentView;
import com.example.taskapi.dto.PageResult;
import com.example.taskapi.mapper.CommentMapper;
import com.example.taskapi.mapper.ProjectMapper;
import com.example.taskapi.mapper.TaskMapper;
import com.example.taskapi.model.Comment;
import org.springframework.stereotype.Service;

/**
 * 评论业务层（第 4 周新增）。
 *
 * <p>三种查询各管一类场景：
 * <ol>
 *   <li>按任务查评论：单表 + 分页（走 BaseMapper.selectPage）</li>
 *   <li>全局查评论：三表 JOIN（走 XML 里的 selectCommentViews），带出任务标题和项目名</li>
 *   <li>项目概览里的评论数：跨表 COUNT（走 CommentMapper.countByProjectId）</li>
 * </ol>
 * "评论属于任务、任务属于项目"这条链决定了：按项目筛评论必须 JOIN，评论表里没有 project_id。
 */
@Service
public class CommentService {

    private final CommentMapper commentMapper;
    private final TaskMapper taskMapper;
    private final ProjectMapper projectMapper;

    public CommentService(CommentMapper commentMapper, TaskMapper taskMapper, ProjectMapper projectMapper) {
        this.commentMapper = commentMapper;
        this.taskMapper = taskMapper;
        this.projectMapper = projectMapper;
    }

    public CommentResponse create(Long taskId, CommentCreateRequest request) {
        // 应用层外键：任务不存在就 404，不能挂一条孤儿评论
        requireTask(taskId);

        Comment entity = new Comment();
        entity.setTaskId(taskId);
        entity.setContent(request.content().trim());
        entity.setAuthor(request.author().trim());
        commentMapper.insert(entity);
        return toResponse(entity);
    }

    /** 某个任务下的评论：分页 + 按内容关键字过滤 */
    public PageResult<CommentResponse> pageByTask(Long taskId, long current, long size, String keyword) {
        requireTask(taskId);

        Page<Comment> page = new Page<>(current, size);
        // 先算好 trim 后的关键字再进 Wrapper：直接写 keyword.trim() 会在 keyword 为 null 时
        // 还没轮到 condition 判断就先 NPE（方法参数是急切求值的）
        String kw = keyword == null || keyword.isBlank() ? null : LikeKeyword.escape(keyword.trim());
        LambdaQueryWrapper<Comment> wrapper = new LambdaQueryWrapper<Comment>()
                .eq(Comment::getTaskId, taskId)
                .like(kw != null, Comment::getContent, kw)
                .orderByDesc(Comment::getId);

        Page<Comment> result = commentMapper.selectPage(page, wrapper);
        var records = result.getRecords().stream().map(CommentService::toResponse).toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    /**
     * 全局评论列表：带任务与项目信息的关联查询（三表 JOIN）。
     *
     * <p>taskId / projectId 传了就校验存在性并 404，规则和"按项目查任务"保持一致：
     * 父资源不存在不能返回空列表，否则调用方会误以为"存在只是没评论"。
     */
    public PageResult<CommentView> pageViews(long current, long size,
                                             String keyword, Long taskId, Long projectId) {
        if (taskId != null) {
            requireTask(taskId);
        }
        if (projectId != null) {
            requireProject(projectId);
        }
        // 同样先 trim 判空，再转义 LIKE 通配符；XML 里是 CONCAT('%', #{keyword}, '%')
        String kw = keyword == null || keyword.isBlank() ? null : LikeKeyword.escape(keyword.trim());

        Page<CommentView> page = new Page<>(current, size);
        Page<CommentView> result = commentMapper.selectCommentViews(page, kw, taskId, projectId);
        return new PageResult<>(result.getRecords(), result.getTotal(), result.getCurrent(), result.getSize());
    }

    public void delete(Long id) {
        if (commentMapper.deleteById(id) == 0) {
            throw new BusinessException(ErrorCode.COMMENT_NOT_FOUND, "评论 " + id + " 不存在");
        }
    }

    private void requireTask(Long taskId) {
        if (taskMapper.selectById(taskId) == null) {
            throw new BusinessException(ErrorCode.TASK_NOT_FOUND, "任务 " + taskId + " 不存在");
        }
    }

    private void requireProject(Long projectId) {
        if (projectMapper.selectById(projectId) == null) {
            throw new BusinessException(ErrorCode.PROJECT_NOT_FOUND, "项目 " + projectId + " 不存在");
        }
    }

    private static CommentResponse toResponse(Comment comment) {
        return new CommentResponse(comment.getId(), comment.getTaskId(), comment.getContent(),
                comment.getAuthor(), comment.getCreatedAt(), comment.getUpdatedAt());
    }
}
