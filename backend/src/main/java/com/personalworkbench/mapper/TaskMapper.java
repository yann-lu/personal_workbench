package com.personalworkbench.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.personalworkbench.dto.TaskQuery;
import com.personalworkbench.entity.Task;
import org.apache.ibatis.annotations.Param;

import java.util.List;

public interface TaskMapper extends BaseMapper<Task> {

    List<Task> selectByViewQuery(@Param("query") TaskQuery query);
}
