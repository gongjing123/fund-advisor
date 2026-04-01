package com.fundadvisor.sim.dto;

public class SimInitResponse {
    private String status;
    private Long accountId;
    private Double initialPrincipal;
    private Double cashBalance;
    private Integer positionCount;

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getAccountId() { return accountId; }
    public void setAccountId(Long accountId) { this.accountId = accountId; }
    public Double getInitialPrincipal() { return initialPrincipal; }
    public void setInitialPrincipal(Double initialPrincipal) { this.initialPrincipal = initialPrincipal; }
    public Double getCashBalance() { return cashBalance; }
    public void setCashBalance(Double cashBalance) { this.cashBalance = cashBalance; }
    public Integer getPositionCount() { return positionCount; }
    public void setPositionCount(Integer positionCount) { this.positionCount = positionCount; }
}
