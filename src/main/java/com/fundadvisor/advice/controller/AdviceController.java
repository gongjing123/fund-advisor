package com.fundadvisor.advice.controller;

import com.fundadvisor.advice.dto.AdviceHistoryResponse;
import com.fundadvisor.advice.dto.AdviceLatestResponse;
import com.fundadvisor.advice.dto.AdviceTaskStartResponse;
import com.fundadvisor.advice.dto.AdviceTaskStatusResponse;
import com.fundadvisor.advice.service.AdviceService;
import com.fundadvisor.security.CurrentUserProvider;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/advice")
public class AdviceController {
    private final AdviceService adviceService;
    private final CurrentUserProvider currentUserProvider;

    public AdviceController(AdviceService adviceService, CurrentUserProvider currentUserProvider) {
        this.adviceService = adviceService;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping("/generate")
    public AdviceTaskStartResponse generate(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return adviceService.startGenerate(user);
    }

    @GetMapping("/task/{taskId}")
    public AdviceTaskStatusResponse getTask(@PathVariable String taskId, HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return adviceService.getTask(taskId, user);
    }

    @GetMapping("/latest")
    public AdviceLatestResponse getLatest(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return adviceService.getLatest(user);
    }

    @GetMapping("/history")
    public AdviceHistoryResponse getHistory(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return adviceService.getHistory(user);
    }
}
