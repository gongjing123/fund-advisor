package com.fundadvisor.position.controller;

import com.fundadvisor.position.dto.PortfolioDailyPnlResponse;
import com.fundadvisor.position.dto.PositionActionRequest;
import com.fundadvisor.position.dto.PositionDailyPnlResponse;
import com.fundadvisor.position.dto.PositionRequest;
import com.fundadvisor.position.dto.PositionResolveResponse;
import com.fundadvisor.position.dto.PositionResponse;
import com.fundadvisor.position.dto.PositionTradeResponse;
import com.fundadvisor.position.service.PositionDailyPnlService;
import com.fundadvisor.position.service.PositionService;
import com.fundadvisor.position.service.PositionTradeService;
import com.fundadvisor.security.CurrentUserProvider;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

@RestController
@RequestMapping("/api/positions")
@Validated
public class PositionController {
    private final PositionService positionService;
    private final PositionTradeService positionTradeService;
    private final PositionDailyPnlService positionDailyPnlService;
    private final CurrentUserProvider currentUserProvider;

    public PositionController(PositionService positionService,
                              PositionTradeService positionTradeService,
                              PositionDailyPnlService positionDailyPnlService,
                              CurrentUserProvider currentUserProvider) {
        this.positionService = positionService;
        this.positionTradeService = positionTradeService;
        this.positionDailyPnlService = positionDailyPnlService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping
    public List<PositionResponse> getPositions(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        positionTradeService.settleDueTrades(user, LocalDate.now());
        return positionService.list(user);
    }

    @GetMapping("/resolve")
    public PositionResolveResponse resolvePosition(@RequestParam(value = "asset_type", required = false) String assetType,
                                                   @RequestParam("code") String code,
                                                   HttpServletRequest request) {
        currentUserProvider.require(request);
        return positionService.resolve(assetType, code);
    }

    @PostMapping
    public PositionResponse createPosition(@Valid @RequestBody PositionRequest positionRequest,
                                           HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return positionService.create(user, positionRequest);
    }

    @PutMapping("/{positionId}")
    public PositionResponse updatePosition(@PathVariable Long positionId,
                                           @Valid @RequestBody PositionRequest positionRequest,
                                           HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return positionService.update(user, positionId, positionRequest);
    }

    @PostMapping("/{positionId}/actions")
    public PositionTradeResponse applyAction(@PathVariable Long positionId,
                                             @Valid @RequestBody PositionActionRequest actionRequest,
                                             HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return positionTradeService.apply(user, positionId, actionRequest);
    }

    @GetMapping("/{positionId}/trades")
    public List<PositionTradeResponse> getTrades(@PathVariable Long positionId,
                                                 HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return positionTradeService.list(user, positionId);
    }

    @GetMapping("/{positionId}/daily-pnl")
    public PositionDailyPnlResponse getPositionDailyPnl(@PathVariable Long positionId,
                                                        HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return positionDailyPnlService.getPositionDailyPnl(user, positionId);
    }

    @GetMapping("/daily-pnl/portfolio")
    public PortfolioDailyPnlResponse getPortfolioDailyPnl(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return positionDailyPnlService.getPortfolioDailyPnl(user);
    }

    @DeleteMapping("/{positionId}")
    public Object deletePosition(@PathVariable Long positionId, HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        positionService.delete(user, positionId);
        return Collections.singletonMap("success", true);
    }
}
