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
import java.util.Map;

@Service
@RequiredArgsConstructor
public class UserService {

    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final LevelTierService levelTierService;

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
        Long c = userMapper.selectCount(new LambdaQueryWrapper<User>().eq(User::getUsername, username));
        if (c != null && c > 0) {
            throw new BusinessException("用户名已存在");
        }
        String raw = password != null && !password.isBlank() ? password : "123456";
        User u = new User();
        u.setUsername(username);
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
}
