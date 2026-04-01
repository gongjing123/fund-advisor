package com.fundadvisor.sim.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class SimDecisionResult {
    private List<SimDecisionAction> actions = new ArrayList<SimDecisionAction>();
    private String portfolioView;
    private String riskWarning;
    private List<String> decisionBasis = new ArrayList<String>();
    private List<String> dataQualityNotes = new ArrayList<String>();
    private LocalDateTime generatedAt;
    private String provider = "rules";
    private String providerDetail;

    public List<SimDecisionAction> getActions() { return actions; }
    public void setActions(List<SimDecisionAction> actions) { this.actions = actions; }
    public String getPortfolioView() { return portfolioView; }
    public void setPortfolioView(String portfolioView) { this.portfolioView = portfolioView; }
    public String getRiskWarning() { return riskWarning; }
    public void setRiskWarning(String riskWarning) { this.riskWarning = riskWarning; }
    public List<String> getDecisionBasis() { return decisionBasis; }
    public void setDecisionBasis(List<String> decisionBasis) { this.decisionBasis = decisionBasis; }
    public List<String> getDataQualityNotes() { return dataQualityNotes; }
    public void setDataQualityNotes(List<String> dataQualityNotes) { this.dataQualityNotes = dataQualityNotes; }
    public LocalDateTime getGeneratedAt() { return generatedAt; }
    public void setGeneratedAt(LocalDateTime generatedAt) { this.generatedAt = generatedAt; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getProviderDetail() { return providerDetail; }
    public void setProviderDetail(String providerDetail) { this.providerDetail = providerDetail; }
}
