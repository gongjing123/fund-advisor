package com.fundadvisor.market.controller;

import com.fundadvisor.market.dto.BottomCandidatesResponse;
import com.fundadvisor.market.dto.CnFundEstimateResponse;
import com.fundadvisor.market.dto.CnFundTrendResponse;
import com.fundadvisor.market.dto.DailyLeadersResponse;
import com.fundadvisor.market.dto.SectorOverviewResponse;
import com.fundadvisor.market.dto.SnapshotResponse;
import com.fundadvisor.market.service.BottomFishingService;
import com.fundadvisor.market.service.CnMarketService;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.market.service.SectorOverviewService;
import com.fundadvisor.security.CurrentUserProvider;
import com.fundadvisor.user.entity.UserEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;

@RestController
@RequestMapping("/api/market")
public class MarketController {
    private final MarketSnapshotService marketSnapshotService;
    private final CnMarketService cnMarketService;
    private final BottomFishingService bottomFishingService;
    private final SectorOverviewService sectorOverviewService;
    private final CurrentUserProvider currentUserProvider;

    public MarketController(MarketSnapshotService marketSnapshotService,
                            CnMarketService cnMarketService,
                            BottomFishingService bottomFishingService,
                            SectorOverviewService sectorOverviewService,
                            CurrentUserProvider currentUserProvider) {
        this.marketSnapshotService = marketSnapshotService;
        this.cnMarketService = cnMarketService;
        this.bottomFishingService = bottomFishingService;
        this.sectorOverviewService = sectorOverviewService;
        this.currentUserProvider = currentUserProvider;
    }

    @GetMapping("/snapshots")
    public SnapshotResponse getSnapshots(HttpServletRequest request) {
        UserEntity user = currentUserProvider.require(request);
        return marketSnapshotService.list(user);
    }

    @GetMapping("/daily-leaders")
    public DailyLeadersResponse getDailyLeaders(HttpServletRequest request) {
        currentUserProvider.require(request);
        return cnMarketService.getDailyLeaders();
    }

    @GetMapping("/bottom-candidates")
    public BottomCandidatesResponse getBottomCandidates(HttpServletRequest request) {
        currentUserProvider.require(request);
        return bottomFishingService.listBottomCandidates();
    }

    @GetMapping("/cn-fund/estimate")
    public CnFundEstimateResponse getCnFundEstimate(@RequestParam("code") String code, HttpServletRequest request) {
        currentUserProvider.require(request);
        return cnMarketService.getCnFundEstimate(code);
    }

    @GetMapping("/cn-fund/trend")
    public CnFundTrendResponse getCnFundTrend(@RequestParam("code") String code, HttpServletRequest request) {
        currentUserProvider.require(request);
        return cnMarketService.getCnFundTrend(code);
    }

    @GetMapping("/sectors")
    public SectorOverviewResponse getSectors(HttpServletRequest request) {
        currentUserProvider.require(request);
        return sectorOverviewService.getSectors();
    }
}
