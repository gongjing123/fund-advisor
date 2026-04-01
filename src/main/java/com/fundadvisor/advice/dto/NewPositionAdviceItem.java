package com.fundadvisor.advice.dto;

import java.util.ArrayList;
import java.util.List;

public class NewPositionAdviceItem {
    private String code;
    private String name;
    private String market;
    private String assetType;
    private Double score;
    private String rationale;
    private String suggestedPosition;
    private String riskWarning;
    private List<String> fitTags = new ArrayList<String>();
    private List<String> evidence = new ArrayList<String>();

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getMarket() { return market; }
    public void setMarket(String market) { this.market = market; }
    public String getAssetType() { return assetType; }
    public void setAssetType(String assetType) { this.assetType = assetType; }
    public Double getScore() { return score; }
    public void setScore(Double score) { this.score = score; }
    public String getRationale() { return rationale; }
    public void setRationale(String rationale) { this.rationale = rationale; }
    public String getSuggestedPosition() { return suggestedPosition; }
    public void setSuggestedPosition(String suggestedPosition) { this.suggestedPosition = suggestedPosition; }
    public String getRiskWarning() { return riskWarning; }
    public void setRiskWarning(String riskWarning) { this.riskWarning = riskWarning; }
    public List<String> getFitTags() { return fitTags; }
    public void setFitTags(List<String> fitTags) { this.fitTags = fitTags; }
    public List<String> getEvidence() { return evidence; }
    public void setEvidence(List<String> evidence) { this.evidence = evidence; }
}
