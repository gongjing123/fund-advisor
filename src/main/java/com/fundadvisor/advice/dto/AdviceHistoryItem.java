package com.fundadvisor.advice.dto;

import java.time.LocalDateTime;

public class AdviceHistoryItem {
    private Long id;
    private LocalDateTime generatedAt;
    private String provider;
    private String providerDetail;
    private String overallMarketView;
    private int holdingCount;
    private int candidateCount;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public LocalDateTime getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(LocalDateTime generatedAt) { this.generatedAt = generatedAt; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getProviderDetail() { return providerDetail; }
    public void setProviderDetail(String providerDetail) { this.providerDetail = providerDetail; }
    public String getOverallMarketView() { return overallMarketView; }
    public void setOverallMarketView(String overallMarketView) { this.overallMarketView = overallMarketView; }
    public int getHoldingCount() { return holdingCount; }
    public void setHoldingCount(int holdingCount) { this.holdingCount = holdingCount; }
    public int getCandidateCount() { return candidateCount; }
    public void setCandidateCount(int candidateCount) { this.candidateCount = candidateCount; }
}
