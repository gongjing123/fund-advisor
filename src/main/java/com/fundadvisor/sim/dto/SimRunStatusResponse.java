package com.fundadvisor.sim.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

public class SimRunStatusResponse {
    private Long runId;
    private LocalDate runDate;
    private String status;
    private String progress;
    private Double startingAsset;
    private Double endingAsset;
    private Double cashBalance;
    private Double marketValue;
    private LocalDateTime updatedAt;
    private SimDecisionResult result;
    private String error;

    public Long getRunId() { return runId; }
    public void setRunId(Long runId) { this.runId = runId; }
    public LocalDate getRunDate() { return runDate; }
    public void setRunDate(LocalDate runDate) { this.runDate = runDate; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getProgress() { return progress; }
    public void setProgress(String progress) { this.progress = progress; }
    public Double getStartingAsset() { return startingAsset; }
    public void setStartingAsset(Double startingAsset) { this.startingAsset = startingAsset; }
    public Double getEndingAsset() { return endingAsset; }
    public void setEndingAsset(Double endingAsset) { this.endingAsset = endingAsset; }
    public Double getCashBalance() { return cashBalance; }
    public void setCashBalance(Double cashBalance) { this.cashBalance = cashBalance; }
    public Double getMarketValue() { return marketValue; }
    public void setMarketValue(Double marketValue) { this.marketValue = marketValue; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
    public SimDecisionResult getResult() { return result; }
    public void setResult(SimDecisionResult result) { this.result = result; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
}
