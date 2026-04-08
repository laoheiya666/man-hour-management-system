package com.workhours.security;

import lombok.Getter;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;

import java.util.List;

@Getter
public class SecurityUser extends User {
    private final Long id;

    public SecurityUser(Long id, String username, String password, String role) {
        super(username, password, List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        this.id = id;
    }
}
