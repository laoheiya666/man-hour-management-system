package com.workhours.controller;

import com.workhours.common.R;
import com.workhours.service.AuthService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @PostMapping("/login")
    public R<Map<String, Object>> login(@RequestBody LoginBody body) {
        return R.ok(authService.login(body.getUsername(), body.getPassword()));
    }

    @PostMapping("/register")
    public R<Map<String, Object>> register(@RequestBody RegisterBody body) {
        return R.ok(authService.register(body.getUsername(), body.getPassword(), body.getDisplayName()));
    }

    /** 注册前校验：全平台用户名唯一 */
    @GetMapping("/username-available")
    public R<Map<String, Object>> usernameAvailable(@RequestParam(required = false) String username) {
        boolean ok = authService.isUsernameAvailable(username);
        return R.ok(Map.of("available", ok));
    }

    @Data
    public static class LoginBody {
        private String username;
        private String password;
    }

    @Data
    public static class RegisterBody {
        private String username;
        private String password;
        /** 可选，对应前端「显示名称」 */
        private String displayName;
    }
}
