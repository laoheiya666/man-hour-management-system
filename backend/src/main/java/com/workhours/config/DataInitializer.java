package com.workhours.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workhours.constant.Roles;
import com.workhours.constant.TaskStatus;
import com.workhours.entity.*;
import com.workhours.mapper.*;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 在表结构已就绪的前提下：若 users 表无任何用户则初始化账号；
 * deploy 仅管理员；local 另含演示业务数据。若已有用户则跳过。
 */
@Component
@Order(2)
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "app.init", name = "enabled", havingValue = "true", matchIfMissing = true)
public class DataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);

    private final AppInitProperties appInitProperties;
    private final UserMapper userMapper;
    private final ProjectMapper projectMapper;
    private final TaskMapper taskMapper;
    private final AnnouncementMapper announcementMapper;
    private final PostMapper postMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(String... args) {
        Long cnt = userMapper.selectCount(new LambdaQueryWrapper<User>());
        if (cnt != null && cnt > 0) {
            log.info("检测到已有用户数据（{} 条），跳过空库初始化。", cnt);
            return;
        }
        if (appInitProperties.isDeployMode()) {
            log.info("运行模式 deploy：用户表为空，仅创建管理员账号（不写入演示/测试业务数据）…");
            User admin = new User();
            admin.setUsername("admin");
            String initialPw = appInitProperties.getDeployAdminInitialPassword();
            if (initialPw == null || initialPw.isBlank()) {
                initialPw = "admin123";
            }
            admin.setPassword(passwordEncoder.encode(initialPw));
            admin.setRole(Roles.ADMIN);
            admin.setLevelScore(80);
            userMapper.insert(admin);
            return;
        }

        log.info("运行模式 local：用户表为空，写入演示账号与示例数据…");
        User admin = new User();
        admin.setUsername("admin");
        admin.setPassword(passwordEncoder.encode("admin123"));
        admin.setRole(Roles.ADMIN);
        admin.setLevelScore(80);
        userMapper.insert(admin);

        User u1 = new User();
        u1.setUsername("user1");
        u1.setPassword(passwordEncoder.encode("user123"));
        u1.setRole(Roles.USER);
        u1.setLevelScore(25);
        userMapper.insert(u1);

        Project proj = new Project();
        proj.setTitle("示例 ERP 升级项目");
        proj.setContent("<p>富文本示例：阶段一需求</p>");
        proj.setLevelLimit(0);
        proj.setCategory("DEV-001");
        proj.setStdWorkHour(new BigDecimal("40"));
        proj.setCreatedBy(admin.getId());
        projectMapper.insert(proj);

        Task task = new Task();
        task.setTitle("接口联调任务");
        task.setProjectId(proj.getId());
        task.setUserId(u1.getId());
        task.setStatus(TaskStatus.PENDING_ACCEPT);
        task.setSubmitDeadline(LocalDateTime.now().plusDays(14));
        task.setDelayCount(0);
        taskMapper.insert(task);

        Announcement ann = new Announcement();
        ann.setTitle("欢迎使用工时系统");
        ann.setContent("<p>首次登录请阅读本公告（强制）</p>");
        ann.setMandatory(true);
        announcementMapper.insert(ann);

        Post post = new Post();
        post.setUserId(admin.getId());
        post.setTitle("论坛示例帖");
        post.setContent("这是一条示例帖子，欢迎讨论。");
        postMapper.insert(post);
    }
}
