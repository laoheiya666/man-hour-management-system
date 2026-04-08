package com.workhours.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.workhours.entity.User;
import com.workhours.mapper.UserMapper;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class DbUserDetailsService implements UserDetailsService {

    private final UserMapper userMapper;

    public DbUserDetailsService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User u = userMapper.selectOne(new LambdaQueryWrapper<User>().eq(User::getUsername, username));
        if (u == null) {
            throw new UsernameNotFoundException(username);
        }
        return new SecurityUser(u.getId(), u.getUsername(), u.getPassword(), u.getRole());
    }

    public UserDetails loadUserById(Long id) {
        User u = userMapper.selectById(id);
        if (u == null) {
            throw new UsernameNotFoundException("id:" + id);
        }
        return new SecurityUser(u.getId(), u.getUsername(), u.getPassword(), u.getRole());
    }
}
