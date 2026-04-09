package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.BusinessException;
import com.workhours.constant.Roles;
import com.workhours.entity.User;
import com.workhours.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final LevelTierService levelTierService;
    private final SystemSettingService systemSettingService;

    public Map<String, Object> toVo(User u) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", u.getId());
        m.put("username", u.getUsername());
        m.put("role", u.getRole());
        m.put("displayName", u.getUsername());
        m.put("levelScore", u.getLevelScore());
        m.put("levelLabel", levelTierService.labelForUserScore(u.getLevelScore() != null ? u.getLevelScore() : 0));
        m.put("avatar", u.getAvatar());
        m.put("createdAt", u.getCreatedAt());
        m.put("updatedAt", u.getUpdatedAt());
        return m;
    }

    /** GET /api/users/me：附加工时简版导出列预设与个人配置 */
    public Map<String, Object> toMeVo(User u) {
        Map<String, Object> m = new HashMap<>(toVo(u));
        m.put("taskListActiveOnly", Boolean.TRUE.equals(u.getTaskListActiveOnly()));
        if (Roles.USER.equals(u.getRole())) {
            m.put("workHourSimpleExportDefaultKeys", systemSettingService.getDefaultEmployeeExportKeys());
            m.put(
                    "workHourSimpleExportPersonalKeys",
                    systemSettingService.parseUserEmployeeExportColumnsOrNull(u.getWorkHourSimpleExportColumns()));
            boolean sumOn =
                    u.getWorkHourExportSummary() == null || Boolean.TRUE.equals(u.getWorkHourExportSummary());
            m.put("workHourExportSummary", sumOn);
        } else {
            m.put("workHourSimpleExportDefaultKeys", systemSettingService.getWorkHourSimpleExportColumnKeys());
            m.put(
                    "workHourSimpleExportPersonalKeys",
                    systemSettingService.parseUserWorkHourExportColumnsOrNull(u.getWorkHourSimpleExportColumns()));
            m.put("workHourExportSummary", null);
        }
        return m;
    }

    /** 员工「我的工时」导出是否附带 Excel 汇总（每用户独立；管理员导出不走此字段）。 */
    public boolean isEmployeeWorkHourExportSummaryEnabled(Long userId) {
        User u = userMapper.selectById(userId);
        if (u == null) {
            return true;
        }
        return u.getWorkHourExportSummary() == null || Boolean.TRUE.equals(u.getWorkHourExportSummary());
    }

    @Transactional
    public void updateWorkHourExportSummary(Long userId, boolean enabled) {
        User u = getById(userId);
        if (!Roles.USER.equals(u.getRole())) {
            throw new BusinessException("仅员工账号可设置个人工时导出汇总");
        }
        u.setWorkHourExportSummary(enabled);
        userMapper.updateById(u);
    }

    /** 员工/管理员：任务列表「仅看在办」偏好（跨设备同步） */
    @Transactional
    public void updateTaskListActiveOnly(Long userId, boolean enabled) {
        User u = getById(userId);
        u.setTaskListActiveOnly(enabled);
        userMapper.updateById(u);
    }

    @Transactional
    public void updateWorkHourExportColumns(Long userId, List<String> columns) {
        User u = getById(userId);
        if (columns == null || columns.isEmpty()) {
            u.setWorkHourSimpleExportColumns(null);
        } else {
            u.setWorkHourSimpleExportColumns(systemSettingService.serializeWorkHourExportColumnsForUser(userId, columns));
        }
        userMapper.updateById(u);
    }

    public User getById(Long id) {
        User u = userMapper.selectById(id);
        if (u == null) {
            throw new BusinessException("用户不存在");
        }
        return u;
    }

    public Page<User> page(int page, int size, String keyword, String role) {
        LambdaQueryWrapper<User> q = new LambdaQueryWrapper<>();
        if (keyword != null && !keyword.isBlank()) {
            q.like(User::getUsername, keyword);
        }
        if (role != null && !role.isBlank()) {
            q.eq(User::getRole, role);
        }
        q.orderByDesc(User::getId);
        return userMapper.selectPage(new Page<>(page, size), q);
    }

    @Transactional
    public User create(String username, String password, String role, Integer levelScore) {
        if (username == null || username.isBlank()) {
            throw new BusinessException("用户名不能为空");
        }
        String uname = username.trim();
        Long c = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, uname));
        if (c != null && c > 0) {
            throw new BusinessException("用户名已存在");
        }
        String raw = password != null && !password.isBlank() ? password : "123456";
        User u = new User();
        u.setUsername(uname);
        u.setPassword(passwordEncoder.encode(raw));
        u.setRole(role != null ? role : Roles.USER);
        u.setLevelScore(levelScore != null ? levelScore : 0);
        userMapper.insert(u);
        return u;
    }

    @Transactional
    public void update(Long id, String newUsername, String newPassword, String role, Integer levelScore) {
        User u = getById(id);
        if (newUsername != null && !newUsername.isBlank() && !newUsername.equals(u.getUsername())) {
            Long c = userMapper.selectCount(new LambdaQueryWrapper<User>()
                    .eq(User::getUsername, newUsername)
                    .ne(User::getId, id));
            if (c != null && c > 0) {
                throw new BusinessException("用户名已存在");
            }
            u.setUsername(newUsername.trim());
        }
        if (newPassword != null && !newPassword.isBlank()) {
            u.setPassword(passwordEncoder.encode(newPassword));
        }
        if (role != null) {
            u.setRole(role);
        }
        if (levelScore != null) {
            u.setLevelScore(Math.max(0, Math.min(100, levelScore)));
        }
        userMapper.updateById(u);
    }

    @Transactional
    public void delete(Long id) {
        userMapper.deleteById(id);
    }

    @Transactional
    public void updateAvatar(Long userId, String avatarUrl) {
        User u = getById(userId);
        u.setAvatar(avatarUrl);
        userMapper.updateById(u);
    }

    @Transactional
    public void updateOwnPassword(Long userId, String currentPassword, String newPassword) {
        if (newPassword == null || newPassword.isBlank()) {
            throw new BusinessException("新密码不能为空");
        }
        User u = getById(userId);
        if (!passwordEncoder.matches(currentPassword, u.getPassword())) {
            throw new BusinessException("当前密码错误");
        }
        String curTrim = currentPassword == null ? "" : currentPassword.trim();
        String newTrim = newPassword.trim();
        if (newTrim.equals(curTrim)) {
            throw new BusinessException("新密码不能与当前密码相同");
        }
        u.setPassword(passwordEncoder.encode(newPassword));
        userMapper.updateById(u);
    }
}
