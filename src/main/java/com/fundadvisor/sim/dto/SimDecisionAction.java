package com.fundadvisor.sim.dto;

public class SimDecisionAction {
    private String code;
    private String name;
    private String assetType;
    private String market;
    private String action;
    private Double amount;
    private String reason;
    private Integer priority;
    private Double executedAmount;
    private Double executedUnits;
    private String status;

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAssetType() { return assetType; }
    public void setAssetType(String assetType) { this.assetType = assetType; }
    public String getMarket() { return market; }
    public void setMarket(String market) { this.market = market; }
    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public Double getAmount() { return amount; }
    public void setAmount(Double amount) { this.amount = amount; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Integer getPriority() { return priority; }
    public void setPriority(Integer priority) { this.priority = priority; }
    public Double getExecutedAmount() { return executedAmount; }
    public void setExecutedAmount(Double executedAmount) { this.executedAmount = executedAmount; }
    public Double getExecutedUnits() { return executedUnits; }
    public void setExecutedUnits(Double executedUnits) { this.executedUnits = executedUnits; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
}
