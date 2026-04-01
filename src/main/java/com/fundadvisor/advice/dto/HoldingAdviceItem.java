package com.fundadvisor.advice.dto;

import java.util.ArrayList;
import java.util.List;

public class HoldingAdviceItem {
    private Long positionId;
    private String code;
    private String name;
    private String action;
    private String status;
    private String rationale;
    private String riskWarning;
    private Double weightPct;
    private String sectorBoard;
    private Double dayChangePct;
    private Double positionReturnPct;
    private Double positionAmount;
    private List<String> evidence = new ArrayList<String>();

    public Long getPositionId() { return positionId; }
    public void setPositionId(Long positionId) { this.positionId = positionId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getRationale() { return rationale; }
    public void setRationale(String rationale) { this.rationale = rationale; }
    public String getRiskWarning() { return riskWarning; }
    public void setRiskWarning(String riskWarning) { this.riskWarning = riskWarning; }
    public Double getWeightPct() { return weightPct; }
    public void setWeightPct(Double weightPct) { this.weightPct = weightPct; }
    public String getSectorBoard() { return sectorBoard; }
    public void setSectorBoard(String sectorBoard) { this.sectorBoard = sectorBoard; }
    public Double getDayChangePct() { return dayChangePct; }
    public void setDayChangePct(Double dayChangePct) { this.dayChangePct = dayChangePct; }
    public Double getPositionReturnPct() { return positionReturnPct; }
    public void setPositionReturnPct(Double positionReturnPct) { this.positionReturnPct = positionReturnPct; }
    public Double getPositionAmount() { return positionAmount; }
    public void setPositionAmount(Double positionAmount) { this.positionAmount = positionAmount; }
    public List<String> getEvidence() { return evidence; }
    public void setEvidence(List<String> evidence) { this.evidence = evidence; }
}
