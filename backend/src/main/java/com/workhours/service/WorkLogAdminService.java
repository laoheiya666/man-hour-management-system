package com.workhours.service;

import com.workhours.common.BusinessException;
import com.workhours.constant.Roles;
import com.workhours.constant.TaskStatus;
import com.workhours.entity.Task;
import com.workhours.entity.User;
import com.workhours.entity.WorkLog;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workhours.mapper.TaskMapper;
import com.workhours.mapper.UserMapper;
import com.workhours.mapper.WorkLogMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class WorkLogAdminService {

    private final WorkLogMapper workLogMapper;
    private final TaskMapper taskMapper;
    private final UserMapper userMapper;

    private void assertAdmin(Long uid) {
        User u = userMapper.selectById(uid);
        if (u == null || !Roles.ADMIN.equals(u.getRole())) {
            throw new BusinessException("需要管理员权限");
        }
    }

    @Transactional
    public WorkLog create(Long taskId, BigDecimal hours, String remark, Boolean isRework, Long adminUserId) {
        assertAdmin(adminUserId);
        if (taskId == null) {
            throw new BusinessException("请指定任务");
        }
        if (hours == null || hours.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("工时必须大于 0");
        }
        Task t = taskMapper.selectById(taskId);
        if (t == null) {
            throw new BusinessException("任务不存在");
        }
        long activeOnProject =
                taskMapper.selectCount(
                        new LambdaQueryWrapper<Task>()
                                .eq(Task::getProjectId, t.getProjectId())
                                .notIn(Task::getStatus, TaskStatus.EXPIRED, TaskStatus.CANCELLED));
        if (activeOnProject > 0) {
            throw new BusinessException("项目已分配任务，不可手工新增工时记录，请通过工时协商中心调整");
        }
        WorkLog wl = new WorkLog();
        wl.setTaskId(taskId);
        wl.setUserId(t.getUserId());
        wl.setActualHours(hours);
        wl.setRemark(remark != null ? remark : "");
        wl.setIsRework(isRework != null && isRework);
        workLogMapper.insert(wl);
        return wl;
    }

    @Transactional
    public WorkLog updateRemarkOnly(Long id, String remark, Long adminUserId) {
        assertAdmin(adminUserId);
        WorkLog wl = workLogMapper.selectById(id);
        if (wl == null) {
            throw new BusinessException("记录不存在");
        }
        if (remark != null) {
            wl.setRemark(remark);
            workLogMapper.updateById(wl);
        }
        return workLogMapper.selectById(id);
    }
}
