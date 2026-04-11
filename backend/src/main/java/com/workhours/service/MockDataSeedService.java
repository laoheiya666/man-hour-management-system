package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workhours.constant.Roles;
import com.workhours.constant.TaskStatus;
import com.workhours.entity.Project;
import com.workhours.entity.Task;
import com.workhours.entity.User;
import com.workhours.entity.WorkLog;
import com.workhours.common.BusinessException;
import com.workhours.config.AppInitProperties;
import com.workhours.mapper.ProjectMapper;
import com.workhours.mapper.TaskMapper;
import com.workhours.mapper.UserMapper;
import com.workhours.mapper.WorkLogMapper;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 测试用批量模拟数据：100 项目、10 用户、50 任务（多状态），幂等（已存在则跳过）。
 */
@Service
@RequiredArgsConstructor
public class MockDataSeedService {

    private static final Logger log = LoggerFactory.getLogger(MockDataSeedService.class);

    public static final String MOCK_PROJECT_TITLE_PREFIX = "【模拟】项目";
    public static final String MOCK_USER_PREFIX = "mock_u";

    private final AppInitProperties appInitProperties;
    private final UserMapper userMapper;
    private final ProjectMapper projectMapper;
    private final TaskMapper taskMapper;
    private final WorkLogMapper workLogMapper;
    private final PasswordEncoder passwordEncoder;

    /** 与 {@link #MOCK_PROJECT_TITLE_PREFIX} 匹配的 Lambda 条件 */
    public boolean mockProjectsAlreadySeeded() {
        Long n = projectMapper.selectCount(
                new LambdaQueryWrapper<Project>().likeRight(Project::getTitle, MOCK_PROJECT_TITLE_PREFIX));
        return n != null && n >= 100;
    }

    @Transactional
    public void seedIfNeeded() {
        if (appInitProperties.isDeployMode()) {
            throw new BusinessException("当前为部署模式（app.init.run-mode=deploy），不允许写入模拟测试数据。");
        }
        if (mockProjectsAlreadySeeded()) {
            log.info("模拟数据已存在（{} 前缀项目 ≥100），跳过 MockDataSeed。", MOCK_PROJECT_TITLE_PREFIX);
            return;
        }

        User admin = userMapper.selectOne(
                new LambdaQueryWrapper<User>().eq(User::getRole, Roles.ADMIN).orderByAsc(User::getId).last("LIMIT 1"));
        if (admin == null) {
            log.warn("未找到管理员账号，无法写入模拟项目（created_by），跳过 MockDataSeed。");
            return;
        }

        int[] levelScores = {22, 35, 48, 55, 62, 68, 75, 82, 88, 95};
        List<Long> employeeIds = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            String uname = String.format("%s%02d", MOCK_USER_PREFIX, i);
            User existing = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getUsername, uname));
            if (existing != null) {
                employeeIds.add(existing.getId());
                continue;
            }
            User u = new User();
            u.setUsername(uname);
            u.setPassword(passwordEncoder.encode("test123"));
            u.setRole(Roles.USER);
            u.setLevelScore(levelScores[i - 1]);
            userMapper.insert(u);
            employeeIds.add(u.getId());
        }

        String[] categories = {"研发", "运维", "测试", "产品", "数据", "安全", "集成"};
        List<Long> projectIds = new ArrayList<>(100);
        for (int i = 1; i <= 100; i++) {
            Project p = new Project();
            p.setTitle(String.format("%s%03d", MOCK_PROJECT_TITLE_PREFIX, i));
            p.setContent("<p>模拟项目说明 " + i + "：需求评审、联调、上线里程碑。</p>");
            p.setLevelLimit((i % 8) * 8);
            p.setCategory(categories[i % categories.length] + "-" + (100 + i % 50));
            p.setStdWorkHour(new BigDecimal(String.format("%.1f", 6.0 + (i % 17) * 2.3 + (i % 3) * 0.7)));
            p.setCreatedBy(admin.getId());
            projectMapper.insert(p);
            projectIds.add(p.getId());
        }

        List<String> statusSequence = new ArrayList<>(50);
        for (int i = 0; i < 7; i++) {
            statusSequence.add(TaskStatus.PENDING_ACCEPT);
        }
        for (int i = 0; i < 7; i++) {
            statusSequence.add(TaskStatus.REJECT_PENDING);
        }
        for (int i = 0; i < 8; i++) {
            statusSequence.add(TaskStatus.IN_PROGRESS);
        }
        for (int i = 0; i < 8; i++) {
            statusSequence.add(TaskStatus.PENDING_REVIEW);
        }
        for (int i = 0; i < 6; i++) {
            statusSequence.add(TaskStatus.SENT_BACK);
        }
        for (int i = 0; i < 10; i++) {
            statusSequence.add(TaskStatus.COMPLETED);
        }
        for (int i = 0; i < 4; i++) {
            statusSequence.add(TaskStatus.CANCELLED);
        }

        LocalDateTime now = LocalDateTime.now();
        List<Task> completedForLogs = new ArrayList<>();

        for (int t = 0; t < 50; t++) {
            Long pid = projectIds.get((t * 7 + 13) % 100);
            Long uid = employeeIds.get(t % 10);
            String st = statusSequence.get(t);

            Task task = new Task();
            task.setTitle(String.format("模拟任务-%02d-%s", t + 1, st));
            task.setProjectId(pid);
            task.setUserId(uid);
            task.setStatus(st);
            task.setDelayCount(t % 4);
            task.setRejectApplyCount(0);
            task.setReworkRound(0);

            task.setSubmitDeadline(now.plusDays(5 + (t % 20)).withHour(18).withMinute(0));

            switch (st) {
                case TaskStatus.PENDING_ACCEPT -> {
                    /* 仅截止时间与默认字段 */
                }
                case TaskStatus.REJECT_PENDING -> {
                    task.setRejectReason("<p>模拟：难度与当前负荷不匹配，申请驳回。</p>");
                    task.setRejectApplyCount(1 + (t % 2));
                }
                case TaskStatus.IN_PROGRESS -> {
                    task.setStartTime(now.minusDays(1 + (t % 5)).withHour(9).withMinute(0));
                }
                case TaskStatus.PENDING_REVIEW -> {
                    task.setStartTime(now.minusDays(8 + (t % 4)).withHour(9).withMinute(0));
                    task.setEndTime(now.minusHours(2 + t % 5));
                }
                case TaskStatus.SENT_BACK -> {
                    task.setStartTime(now.minusDays(10).withHour(10).withMinute(0));
                    task.setEndTime(now.minusDays(2).withHour(19).withMinute(0));
                    task.setReworkRound(1 + (t % 2));
                    task.setReworkDeadline(now.plusDays(3 + (t % 5)).withHour(18).withMinute(0));
                    task.setRejectReason("<p>模拟管理员打回：请补充接口文档与自测说明。</p>");
                }
                case TaskStatus.COMPLETED -> {
                    task.setStartTime(now.minusDays(20 + (t % 10)).withHour(9).withMinute(30));
                    task.setEndTime(now.minusDays(2 + (t % 3)).withHour(17).withMinute(40));
                    if (t % 3 == 0) {
                        task.setReworkRound(1);
                    }
                }
                case TaskStatus.CANCELLED -> {
                    task.setRejectReason("<p>模拟：项目范围变更，任务取消。</p>");
                }
                default -> {
                }
            }

            task.setAssignedAt(now.minusDays(25 - (t % 12)).withHour(9 + (t % 8)).withMinute((t * 7) % 60));
            taskMapper.insert(task);
            if (TaskStatus.COMPLETED.equals(st)) {
                completedForLogs.add(task);
            }
        }

        for (Task done : completedForLogs) {
            boolean rework = done.getReworkRound() != null && done.getReworkRound() > 0;
            WorkLog wl = new WorkLog();
            wl.setTaskId(done.getId());
            wl.setUserId(done.getUserId());
            wl.setActualHours(new BigDecimal(String.format("%.1f", 4.0 + (done.getId() % 17) * 0.35)));
            wl.setIsRework(rework);
            wl.setRemark(rework ? "返工段工时" : "首段核定工时");
            workLogMapper.insert(wl);
        }

        log.info("MockDataSeed 完成：项目 100、测试用户 {}、任务 50（含完工工时 {} 条）。",
                MOCK_USER_PREFIX + "01.." + MOCK_USER_PREFIX + "10",
                completedForLogs.size());
    }
}
