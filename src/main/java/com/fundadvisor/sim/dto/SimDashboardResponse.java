package com.fundadvisor.sim.dto;

import java.util.ArrayList;
import java.util.List;

public class SimDashboardResponse {
    private Double initialPrincipal;
    private Double latestAsset;
    private Double cashBalance;
    private Double marketValue;
    private List<SimPerformancePoint> performance = new ArrayList<SimPerformancePoint>();
    private List<SimTradeResponse> trades = new ArrayList<SimTradeResponse>();
    private List<SimHoldingCompareItem> holdingCompare = new ArrayList<SimHoldingCompareItem>();
    private List<SimStageStats> stageStats = new ArrayList<SimStageStats>();
    private SimRunStatusResponse latestRun;

    public Double getInitialPrincipal() { return initialPrincipal; }
    public void setInitialPrincipal(Double initialPrincipal) { this.initialPrincipal = initialPrincipal; }
    public Double getLatestAsset() { return latestAsset; }
    public void setLatestAsset(Double latestAsset) { this.latestAsset = latestAsset; }
    public Double getCashBalance() { return cashBalance; }
    public void setCashBalance(Double cashBalance) { this.cashBalance = cashBalance; }
    public Double getMarketValue() { return marketValue; }
    public void setMarketValue(Double marketValue) { this.marketValue = marketValue; }
    public List<SimPerformancePoint> getPerformance() { return performance; }
    public void setPerformance(List<SimPerformancePoint> performance) { this.performance = performance; }
    public List<SimTradeResponse> getTrades() { return trades; }
    public void setTrades(List<SimTradeResponse> trades) { this.trades = trades; }
    public List<SimHoldingCompareItem> getHoldingCompare() { return holdingCompare; }
    public void setHoldingCompare(List<SimHoldingCompareItem> holdingCompare) { this.holdingCompare = holdingCompare; }
    public List<SimStageStats> getStageStats() { return stageStats; }
    public void setStageStats(List<SimStageStats> stageStats) { this.stageStats = stageStats; }
    public SimRunStatusResponse getLatestRun() { return latestRun; }
    public void setLatestRun(SimRunStatusResponse latestRun) { this.latestRun = latestRun; }
}
