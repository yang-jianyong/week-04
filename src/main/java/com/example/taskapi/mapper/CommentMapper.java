package com.example.taskapi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.taskapi.dto.CommentView;
import com.example.taskapi.model.Comment;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 评论 Mapper。
 *
 * <p>单表增删改查直接用 BaseMapper；
 * 需要 JOIN 的两条查询写在 resources/mapper/CommentMapper.xml 里（第 4 周的"关联查询"）。
 */
@Mapper
public interface CommentMapper extends BaseMapper<Comment> {

    /**
     * 评论三表关联查询（task_comment JOIN task JOIN project），支持按关键字 / 任务 / 项目筛选，分页。
     *
     * <p>返回类型直接是 {@code Page<CommentView>}：MyBatis-Plus 的分页插件会自动把这条 SQL
     * 改写成三条——一条 COUNT 算 total，一条 LIMIT 取当前页，不需要手写分页逻辑。
     */
    Page<CommentView> selectCommentViews(Page<CommentView> page,
                                         @Param("keyword") String keyword,
                                         @Param("taskId") Long taskId,
                                         @Param("projectId") Long projectId);

    /**
     * 跨表统计：某个项目下所有任务的评论总数（task_comment JOIN task）。
     *
     * <p>评论表里只有 task_id，没有 project_id；要按项目统计就必须 JOIN task，
     * 这就是"关联查询"和"单表查询"的区别。
     */
    @Select("SELECT COUNT(*) FROM task_comment c JOIN task t ON t.id = c.task_id WHERE t.project_id = #{projectId}")
    long countByProjectId(@Param("projectId") Long projectId);
}
