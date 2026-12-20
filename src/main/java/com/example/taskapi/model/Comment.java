package com.example.taskapi.model;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDateTime;

/**
 * 任务评论实体，对应 task_comment 表（第 4 周新增）。
 *
 * <p>评论是任务的子资源：一条评论只属于一个任务（task_id），
 * 任务被删除时它的评论一起删（由 TaskService.delete 的事务保证，数据库不建外键）。
 *
 * <p>和 Task 一样是可变类：MyBatis-Plus 靠无参构造 + setter 注入查询结果，
 * record 只用来做 DTO。
 */
@TableName("task_comment")
public class Comment {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    /** 所属任务，对应 task.id */
    @TableField("task_id")
    private Long taskId;

    private String content;

    /** 评论人（本周没有登录体系，由客户端传入） */
    private String author;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    public Comment() {
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getTaskId() {
        return taskId;
    }

    public void setTaskId(Long taskId) {
        this.taskId = taskId;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getAuthor() {
        return author;
    }

    public void setAuthor(String author) {
        this.author = author;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
