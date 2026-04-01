package com.fundadvisor.advice.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class DailyAdviceResult {
    private List<HoldingAdviceItem> holdingAdvice = new ArrayList<HoldingAdviceItem>();
    private List<NewPositionAdviceItem> newPositionAdvice = new ArrayList<NewPositionAdviceItem>();
    private List<String> priorityActions = new ArrayList<String>();
    private List<String> portfolioDiagnosis = new ArrayList<String>();
    private List<String> watchItems = new ArrayList<String>();
    private List<String> decisionBasis = new ArrayList<String>();
    private List<String> dataQualityNotes = new ArrayList<String>();
    private String overallMarketView;
    private String riskWarning;
    private LocalDateTime generatedAt;
    private String provider = "rules";
    private String providerDetail;

    public List<HoldingAdviceItem> getHoldingAdvice() { return holdingAdvice; }
    public void setHoldingAdvice(List<HoldingAdviceItem> holdingAdvice) { this.holdingAdvice = holdingAdvice; }
    public List<NewPositionAdviceItem> getNewPositionAdvice() { return newPositionAdvice; }
    public void setNewPositionAdvice(List<NewPositionAdviceItem> newPositionAdvice) { this.newPositionAdvice = newPositionAdvice; }
    public List<String> getPriorityActions() { return priorityActions; }
    public void setPriorityActions(List<String> priorityActions) { this.priorityActions = priorityActions; }
    public List<String> getPortfolioDiagnosis() { return portfolioDiagnosis; }
    public void setPortfolioDiagnosis(List<String> portfolioDiagnosis) { this.portfolioDiagnosis = portfolioDiagnosis; }
    public List<String> getWatchItems() { return watchItems; }
    public void setWatchItems(List<String> watchItems) { this.watchItems = watchItems; }
    public List<String> getDecisionBasis() { return decisionBasis; }
    public void setDecisionBasis(List<String> decisionBasis) { this.decisionBasis = decisionBasis; }
    public List<String> getDataQualityNotes() { return dataQualityNotes; }
    public void setDataQualityNotes(List<String> dataQualityNotes) { this.dataQualityNotes = dataQualityNotes; }
    public String getOverallMarketView() { return overallMarketView; }
    public void setOverallMarketView(String overallMarketView) { this.overallMarketView = overallMarketView; }
    public String getRiskWarning() { return riskWarning; }
    public void setRiskWarning(String riskWarning) { this.riskWarning = riskWarning; }
    public LocalDateTime getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(LocalDateTime generatedAt) { this.generatedAt = generatedAt; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getProviderDetail() { return providerDetail; }
    public void setProviderDetail(String providerDetail) { this.providerDetail = providerDetail; }
}
