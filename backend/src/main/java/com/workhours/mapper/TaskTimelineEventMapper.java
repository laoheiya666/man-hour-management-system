package com.workhours.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.workhours.entity.TaskTimelineEvent;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface TaskTimelineEventMapper extends BaseMapper<TaskTimelineEvent> {
}
