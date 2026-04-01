package com.fundadvisor.sim.dto;

public class SimHoldingCompareItem {
    private String code;
    private String name;
    private Double realAmount;
    private Double simAmount;
    private Double realUnits;
    private Double simUnits;

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Double getRealAmount() { return realAmount; }
    public void setRealAmount(Double realAmount) { this.realAmount = realAmount; }
    public Double getSimAmount() { return simAmount; }
    public void setSimAmount(Double simAmount) { this.simAmount = simAmount; }
    public Double getRealUnits() { return realUnits; }
    public void setRealUnits(Double realUnits) { this.realUnits = realUnits; }
    public Double getSimUnits() { return simUnits; }
    public void setSimUnits(Double simUnits) { this.simUnits = simUnits; }
}
