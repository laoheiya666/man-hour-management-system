package com.workhours.util;

import com.workhours.common.BusinessException;
import com.workhours.security.SecurityUser;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

public final class CurrentUser {
    private CurrentUser() {}

    public static SecurityUser require() {
        Authentication a = SecurityContextHolder.getContext().getAuthentication();
        if (a == null || !(a.getPrincipal() instanceof SecurityUser su)) {
            throw new BusinessException("未登录");
        }
        return su;
    }

    public static Long id() {
        return require().getId();
    }
}
