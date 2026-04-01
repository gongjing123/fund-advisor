package com.fundadvisor.auth.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fundadvisor.auth.dto.LoginRequest;
import com.fundadvisor.auth.dto.RegisterRequest;
import com.fundadvisor.auth.dto.TokenResponse;
import com.fundadvisor.auth.dto.UserResponse;
import com.fundadvisor.security.CurrentUserProvider;
import com.fundadvisor.security.JwtService;
import com.fundadvisor.security.PasswordService;
import com.fundadvisor.user.entity.UserEntity;
import com.fundadvisor.user.mapper.UserMapper;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;

@RestController
@RequestMapping("/api/auth")
@Validated
public class AuthController {
    private final UserMapper userMapper;
    private final PasswordService passwordService;
    private final JwtService jwtService;
    private final CurrentUserProvider currentUserProvider;

    public AuthController(UserMapper userMapper, PasswordService passwordService, JwtService jwtService, CurrentUserProvider currentUserProvider) {
        this.userMapper = userMapper;
        this.passwordService = passwordService;
        this.jwtService = jwtService;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping("/register")
    public TokenResponse register(@Valid @RequestBody RegisterRequest request) {
        Long existingCount = userMapper.selectCount(new LambdaQueryWrapper<UserEntity>()
                .eq(UserEntity::getUsername, request.getUsername()));
        if (existingCount != null && existingCount.longValue() > 0L) {
            throw new IllegalArgumentException("Username already exists");
        }
        UserEntity user = new UserEntity();
        user.setUsername(request.getUsername());
        user.setPasswordHash(passwordService.hash(request.getPassword()));
        userMapper.insert(user);
        return new TokenResponse(jwtService.createAccessToken(user.getUsername()));
    }

    @PostMapping("/login")
    public TokenResponse login(@Valid @RequestBody LoginRequest request) {
        UserEntity user = userMapper.selectOne(new LambdaQueryWrapper<UserEntity>()
                .eq(UserEntity::getUsername, request.getUsername())
                .last("limit 1"));
        if (user == null || !passwordService.verify(request.getPassword(), user.getPasswordHash())) {
            throw new BadCredentialsException("Incorrect username or password");
        }
        return new TokenResponse(jwtService.createAccessToken(user.getUsername()));
    }

    @GetMapping("/me")
    public UserResponse me(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return new UserResponse(user.getId(), user.getUsername());
    }
}
