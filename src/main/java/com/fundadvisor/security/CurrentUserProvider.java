package com.fundadvisor.security;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fundadvisor.user.entity.UserEntity;
import com.fundadvisor.user.mapper.UserMapper;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;

@Component
public class CurrentUserProvider {
    private final JwtService jwtService;
    private final UserMapper userMapper;

    public CurrentUserProvider(JwtService jwtService, UserMapper userMapper) {
        this.jwtService = jwtService;
        this.userMapper = userMapper;
    }

    public UserEntity require(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            throw new BadCredentialsException("Invalid authentication");
        }
        String token = header.substring("Bearer ".length()).trim();
        String username = jwtService.parseSubject(token).orElseThrow(() -> new BadCredentialsException("Invalid authentication"));
        UserEntity user = userMapper.selectOne(new LambdaQueryWrapper<UserEntity>()
                .eq(UserEntity::getUsername, username)
                .last("limit 1"));
        if (user == null) {
            throw new BadCredentialsException("User not found");
        }
        return user;
    }
}
