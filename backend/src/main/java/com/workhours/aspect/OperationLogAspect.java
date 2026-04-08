package com.workhours.aspect;

import com.workhours.entity.OperationLog;
import com.workhours.mapper.OperationLogMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;

@Aspect
@Component
@RequiredArgsConstructor
public class OperationLogAspect {

    private final OperationLogMapper operationLogMapper;

    @Around("execution(* com.workhours.controller..*(..)) && !execution(* com.workhours.controller.AuthController.*(..))")
    public Object around(ProceedingJoinPoint pjp) throws Throwable {
        Object result = pjp.proceed();
        try {
            String name = pjp.getSignature().toShortString();
            Authentication a = SecurityContextHolder.getContext().getAuthentication();
            Long uid = null;
            String uname = null;
            if (a != null && a.isAuthenticated() && a.getPrincipal() instanceof com.workhours.security.SecurityUser su) {
                uid = su.getId();
                uname = su.getUsername();
            }
            String ip = null;
            ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attrs != null) {
                HttpServletRequest req = attrs.getRequest();
                ip = req.getRemoteAddr();
            }
            OperationLog log = new OperationLog();
            log.setUserId(uid);
            log.setUsername(uname);
            log.setAction(name);
            log.setDetail("");
            log.setIp(ip);
            log.setCreatedAt(LocalDateTime.now());
            operationLogMapper.insert(log);
        } catch (Exception ignored) {
        }
        return result;
    }
}
