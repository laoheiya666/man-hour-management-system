package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.workhours.common.BusinessException;
import com.workhours.constant.Roles;
import com.workhours.entity.User;
import com.workhours.mapper.UserMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.SQLIntegrityConstraintViolationException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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
        m.put("displayName", u.effectiveDisplayName());
        m.put("customDisplayName", u.getDisplayName());
        m.put("levelScore", u.getLevelScore());
        m.put("levelLabel", levelTierService.labelForUserScore(u.getLevelScore() != null ? u.getLevelScore() : 0));
        m.put("avatar", u.getAvatar());
        // 已过期封禁不再展示「封禁至」时间，避免列表显示陈旧时间戳
        m.put("bannedUntil", u.isCurrentlyBanned() ? u.getBannedUntil() : null);
        m.put("banned", u.isCurrentlyBanned());
        m.put("createdAt", u.getCreatedAt());
        m.put("updatedAt", u.getUpdatedAt());
        return m;
    }

    /** 登录/鉴权失败时的中文说明 */
    public static String banMessageForUser(User u) {
        if (u == null || !u.isCurrentlyBanned()) {
            return "账号状态异常";
        }
        LocalDateTime t = u.getBannedUntil();
        if (t != null && t.getYear() >= 9999) {
            return "账号已被永久封禁，无法使用系统。如有疑问请联系管理员。";
        }
        String until = t != null
                ? t.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                : "";
        return "账号已被封禁，预计至 " + until + " 前无法使用系统。如有疑问请联系管理员。";
    }

    /**
     * @param preset 1h | 1d | 1w | 1m | permanent | custom
     */
    public static LocalDateTime computeBanUntil(String preset, Integer customHours) {
        LocalDateTime now = LocalDateTime.now();
        if (preset == null || preset.isBlank()) {
            throw new BusinessException("请选择封禁时长");
        }
        return switch (preset.trim()) {
            case "1h" -> now.plusHours(1);
            case "1d" -> now.plusDays(1);
            case "1w" -> now.plusWeeks(1);
            case "1m" -> now.plusMonths(1);
            case "permanent" -> LocalDateTime.of(9999, 12, 31, 23, 59, 59);
            case "custom" -> {
                int h = customHours != null && customHours > 0 ? customHours : 1;
                if (h > 24 * 366 * 5) {
                    throw new BusinessException("自定义封禁时长不能超过 5 年（按小时计）");
                }
                yield now.plusHours(h);
            }
            default -> throw new BusinessException("无效的封禁时长类型");
        };
    }

    @Transactional
    public void banUser(Long targetId, String preset, Integer customHours, Long operatorId) {
        if (operatorId != null && operatorId.equals(targetId)) {
            throw new BusinessException("不能封禁当前登录账号");
        }
        User u = getById(targetId);
        u.setBannedUntil(computeBanUntil(preset, customHours));
        userMapper.updateById(u);
    }

    @Transactional
    public void unbanUser(Long targetId) {
        getById(targetId);
        // MyBatis-Plus 默认 updateById 会忽略 null 字段，必须用显式 SET banned_until=NULL
        userMapper.update(
                null,
                new LambdaUpdateWrapper<User>().set(User::getBannedUntil, null).eq(User::getId, targetId));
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
            String kw = keyword.trim();
            q.and(w -> w.like(User::getUsername, kw).or().like(User::getDisplayName, kw));
        }
        if (role != null && !role.isBlank()) {
            q.eq(User::getRole, role);
        }
        q.orderByDesc(User::getId);
        return userMapper.selectPage(new Page<>(page, size), q);
    }

    /**
     * 登录名与自定义显示名共用全局命名空间：任意非空字符串不能同时作为两个不同账号的「登录名」或「显示名」出现
     * （排除当前用户自身行，用于更新场景）。
     */
    public void assertGlobalNameUnique(Long excludeUserId, String label) {
        if (label == null || label.isBlank()) {
            return;
        }
        String trimmed = label.trim();
        LambdaQueryWrapper<User> q = new LambdaQueryWrapper<>();
        if (excludeUserId != null) {
            q.ne(User::getId, excludeUserId);
        }
        q.and(w -> w.eq(User::getUsername, trimmed).or().eq(User::getDisplayName, trimmed));
        Long cnt = userMapper.selectCount(q);
        if (cnt != null && cnt > 0) {
            throw new BusinessException("该名称已被占用（登录名与显示名全局不可重复）");
        }
    }

    /** 与注册一致：空串存 null；最长 128 字符 */
    public static String normalizeDisplayName(String raw) {
        if (raw == null) {
            return null;
        }
        String d = raw.trim();
        if (d.isEmpty()) {
            return null;
        }
        if (d.length() > 128) {
            throw new BusinessException("显示名称最长 128 个字符");
        }
        return d;
    }

    @Transactional
    public User create(String username, String password, String role, Integer levelScore, String displayNameRaw) {
        if (username == null || username.isBlank()) {
            throw new BusinessException("用户名不能为空");
        }
        String uname = username.trim();
        assertGlobalNameUnique(null, uname);
        String nd = normalizeDisplayName(displayNameRaw);
        if (nd != null && !uname.equalsIgnoreCase(nd)) {
            assertGlobalNameUnique(null, nd);
        }
        String raw = password != null && !password.isBlank() ? password : "123456";
        User u = new User();
        u.setUsername(uname);
        u.setPassword(passwordEncoder.encode(raw));
        u.setRole(role != null ? role : Roles.USER);
        u.setLevelScore(levelScore != null ? levelScore : 0);
        u.setDisplayName(nd);
        userMapper.insert(u);
        return u;
    }

    @Transactional
    public void update(Long id, String newUsername, String newPassword, String role, Integer levelScore, String displayNameRaw) {
        User u = getById(id);
        if (newUsername != null && !newUsername.isBlank() && !newUsername.equals(u.getUsername())) {
            assertGlobalNameUnique(id, newUsername.trim());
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
        if (displayNameRaw != null) {
            String nd = normalizeDisplayName(displayNameRaw);
            if (nd != null && !nd.equalsIgnoreCase(u.getUsername())) {
                assertGlobalNameUnique(id, nd);
            }
            u.setDisplayName(nd);
        }
        userMapper.updateById(u);
    }

    @Transactional
    public void updateMyDisplayName(Long userId, String displayNameRaw) {
        User u = getById(userId);
        String nd = normalizeDisplayName(displayNameRaw);
        if (nd != null && !nd.equalsIgnoreCase(u.getUsername())) {
            assertGlobalNameUnique(userId, nd);
        }
        u.setDisplayName(nd);
        userMapper.updateById(u);
    }

    private static final String USER_DELETE_FK_MSG =
            "无法删除该用户：仍存在关联的任务、工时、项目或其它业务数据，请先处理关联数据后再删除。";

    private static boolean isSqlFkViolation(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof SQLIntegrityConstraintViolationException) {
                return true;
            }
        }
        return false;
    }

    @Transactional
    public void delete(Long id) {
        try {
            userMapper.deleteById(id);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(USER_DELETE_FK_MSG);
        } catch (RuntimeException e) {
            if (isSqlFkViolation(e)) {
                throw new BusinessException(USER_DELETE_FK_MSG);
            }
            throw e;
        }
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
