package com.example.taskapi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.taskapi.model.TaskStatusLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * 任务状态流转日志 Mapper：只有单表读写，BaseMapper 已够用。
 */
@Mapper
public interface TaskStatusLogMapper extends BaseMapper<TaskStatusLog> {
}
