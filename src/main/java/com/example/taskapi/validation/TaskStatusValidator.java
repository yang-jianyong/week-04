package com.example.taskapi.validation;

import com.example.taskapi.common.TaskStatus;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * ValidTaskStatus 的实现。
 *
 * <p>约定：值为 null 时返回 true，把"必填"交给 @NotBlank 之类的注解，
 * 一个校验器只负责一件事。
 *
 * <p>合法值从 {@link TaskStatus} 枚举读，不再在这里重复写一份字符串集合。
 */
public class TaskStatusValidator implements ConstraintValidator<ValidTaskStatus, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return TaskStatus.isValid(value);
    }
}
