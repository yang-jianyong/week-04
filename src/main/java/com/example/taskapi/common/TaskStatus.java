package com.example.taskapi.common;

import java.util.Optional;

/**
 * 任务状态枚举 + 状态机规则（第 4 周新增）。
 *
 * <p>为什么要有这个枚举：原来 "TODO"/"DOING"/"DONE" 三个字符串散落在
 * 校验器（TaskStatusValidator）、业务层（TaskService 的默认值与流转规则）、
 * 项目服务（ProjectService 的默认状态）三处——改一个值要全文搜索，
 * 漏改一处就出现"能存进去但流转不了"的脏数据。
 * 现在枚举是唯一事实来源：校验、默认值、流转规则都从它读。
 *
 * <pre>
 * TODO  → DOING            （开始做）
 * DOING → TODO | DONE      （暂停 / 完成）
 * DONE  → DOING            （重新打开）
 * </pre>
 */
public enum TaskStatus {

    TODO, DOING, DONE;

    /**
     * 字符串 → 枚举。非法值返回 Optional.empty()，由调用方决定抛 400 还是 409。
     * 对 null 宽容：把"必填"交给 @NotBlank，枚举只负责"值合不合法"。
     */
    public static Optional<TaskStatus> from(String value) {
        if (value == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(value.trim().toUpperCase()));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** 给自定义校验器用：null 视为通过（必填另有注解 @NotBlank） */
    public static boolean isValid(String value) {
        return value == null || from(value).isPresent();
    }

    /** 状态机：当前状态能否流转到目标状态 */
    public boolean canTransitionTo(TaskStatus target) {
        return switch (this) {
            case TODO -> target == DOING;
            case DOING -> target == TODO || target == DONE;
            case DONE -> target == DOING;
        };
    }
}
