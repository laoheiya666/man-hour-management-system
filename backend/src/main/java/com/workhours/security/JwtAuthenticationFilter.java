package com.workhours.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workhours.entity.User;
import com.workhours.mapper.UserMapper;
import com.workhours.service.UserService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtUtil jwtUtil;
    private final DbUserDetailsService dbUserDetailsService;
    private final UserMapper userMapper;
    private final ObjectMapper objectMapper;

    public JwtAuthenticationFilter(
            JwtUtil jwtUtil,
            DbUserDetailsService dbUserDetailsService,
            UserMapper userMapper,
            ObjectMapper objectMapper) {
        this.jwtUtil = jwtUtil;
        this.dbUserDetailsService = dbUserDetailsService;
        this.userMapper = userMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            try {
                Long uid = jwtUtil.userIdFromToken(token);
                User dbUser = userMapper.selectById(uid);
                if (dbUser != null && dbUser.isCurrentlyBanned()) {
                    writeJsonForbidden(response, UserService.banMessageForUser(dbUser));
                    return;
                }
                if (SecurityContextHolder.getContext().getAuthentication() == null) {
                    SecurityUser user = (SecurityUser) dbUserDetailsService.loadUserById(uid);
                    var auth = new UsernamePasswordAuthenticationToken(
                            user, null, user.getAuthorities());
                    auth.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(auth);
                }
            } catch (Exception ignored) {
                // invalid token -> anonymous
            }
        }
        filterChain.doFilter(request, response);
    }

    private void writeJsonForbidden(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json;charset=UTF-8");
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", 403);
        m.put("message", message != null ? message : "");
        objectMapper.writeValue(response.getWriter(), m);
    }
}
