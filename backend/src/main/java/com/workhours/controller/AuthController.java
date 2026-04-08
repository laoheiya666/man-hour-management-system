package com.workhours.controller;

import com.workhours.common.R;
import com.workhours.service.AuthService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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
        return R.ok(authService.register(body.getUsername(), body.getPassword()));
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
    }
}
