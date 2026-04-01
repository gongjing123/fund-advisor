package com.fundadvisor.sim.controller;

import com.fundadvisor.security.CurrentUserProvider;
import com.fundadvisor.sim.dto.SimDashboardResponse;
import com.fundadvisor.sim.dto.SimInitResponse;
import com.fundadvisor.sim.dto.SimRunConfirmRequest;
import com.fundadvisor.sim.dto.SimRunPreviewResponse;
import com.fundadvisor.sim.dto.SimRunStartResponse;
import com.fundadvisor.sim.dto.SimRunStatusResponse;
import com.fundadvisor.sim.dto.SimResetResponse;
import com.fundadvisor.sim.service.SimService;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/sim")
public class SimController {
    private final SimService simService;
    private final CurrentUserProvider currentUserProvider;

    public SimController(SimService simService, CurrentUserProvider currentUserProvider) {
        this.simService = simService;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping("/init")
    public SimInitResponse init(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return simService.init(user);
    }

    @PostMapping("/run")
    public SimRunPreviewResponse run(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return simService.startRun(user);
    }

    @PostMapping("/run/confirm")
    public SimRunStartResponse confirmRun(@RequestBody SimRunConfirmRequest confirmRequest,
                                          HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return simService.confirmRun(user, confirmRequest);
    }

    @PostMapping("/reset")
    public SimResetResponse reset(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return simService.reset(user);
    }

    @GetMapping("/runs/{runId}")
    public SimRunStatusResponse getRun(@PathVariable Long runId, HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return simService.getRun(user, runId);
    }

    @GetMapping("/dashboard")
    public SimDashboardResponse getDashboard(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return simService.getDashboard(user);
    }
}
