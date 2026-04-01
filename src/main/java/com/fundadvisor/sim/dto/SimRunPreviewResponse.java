package com.fundadvisor.sim.dto;

import java.time.LocalDateTime;

public class SimRunPreviewResponse {
    private String status;
    private String previewId;
    private LocalDateTime generatedAt;
    private Double cashBalance;
    private Double marketValue;
    private Double startingAsset;
    private SimDecisionResult result;

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getPreviewId() { return previewId; }
    public void setPreviewId(String previewId) { this.previewId = previewId; }
    public LocalDateTime getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(LocalDateTime generatedAt) { this.generatedAt = generatedAt; }
    public Double getCashBalance() { return cashBalance; }
    public void setCashBalance(Double cashBalance) { this.cashBalance = cashBalance; }
    public Double getMarketValue() { return marketValue; }
    public void setMarketValue(Double marketValue) { this.marketValue = marketValue; }
    public Double getStartingAsset() { return startingAsset; }
    public void setStartingAsset(Double startingAsset) { this.startingAsset = startingAsset; }
    public SimDecisionResult getResult() { return result; }
    public void setResult(SimDecisionResult result) { this.result = result; }
}
