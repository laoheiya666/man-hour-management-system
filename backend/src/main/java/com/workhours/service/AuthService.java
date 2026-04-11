package com.workhours.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workhours.common.BusinessException;
import com.workhours.constant.Roles;
import com.workhours.entity.User;
import com.workhours.mapper.UserMapper;
import com.workhours.security.JwtUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserMapper userMapper;
    private final UserService userService;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;

    public Map<String, Object> login(String username, String password) {
        User u = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getUsername, username));
        if (u == null || !passwordEncoder.matches(password, u.getPassword())) {
            throw new BusinessException("用户名或密码错误");
        }
        if (u.isCurrentlyBanned()) {
            throw new BusinessException(UserService.banMessageForUser(u));
        }
        return buildTokenResponse(u);
    }

    public boolean isUsernameAvailable(String username) {
        String name = normalizeUsername(username);
        if (name == null) {
            return false;
        }
        Long c = userMapper.selectCount(
                new LambdaQueryWrapper<User>()
                        .and(w -> w.eq(User::getUsername, name).or().eq(User::getDisplayName, name)));
        return c == null || c == 0;
    }

    private static String normalizeUsername(String username) {
        if (username == null) {
            return null;
        }
        String name = username.trim();
        if (name.isEmpty()) {
            return null;
        }
        if (name.length() < 2 || name.length() > 64) {
            return null;
        }
        return name;
    }

    @Transactional
    public Map<String, Object> register(String username, String password, String displayNameRaw) {
        String name = normalizeUsername(username);
        if (name == null) {
            throw new BusinessException("用户名长度应为 2～64 个字符");
        }
        if (!isUsernameAvailable(name)) {
            throw new BusinessException("用户名已存在或与已有显示名冲突");
        }
        String nd = UserService.normalizeDisplayName(displayNameRaw);
        if (nd != null && !name.equalsIgnoreCase(nd)) {
            userService.assertGlobalNameUnique(null, nd);
        }
        User u = new User();
        u.setUsername(name);
        u.setDisplayName(nd);
        if (password == null || password.isBlank()) {
            throw new BusinessException("密码不能为空");
        }
        u.setPassword(passwordEncoder.encode(password));
        u.setRole(Roles.USER);
        u.setLevelScore(5);
        userMapper.insert(u);
        return buildTokenResponse(u);
    }

    private Map<String, Object> buildTokenResponse(User u) {
        String token = jwtUtil.createToken(u.getId(), u.getUsername(), u.getRole());
        Map<String, Object> userMap = new HashMap<>();
        userMap.put("id", u.getId());
        userMap.put("username", u.getUsername());
        userMap.put("role", u.getRole());
        userMap.put("displayName", u.effectiveDisplayName());
        Map<String, Object> res = new HashMap<>();
        res.put("token", token);
        res.put("user", userMap);
        return res;
    }
}
