package com.fundadvisor.market.dto;

public class CnFundEstimateResponse {
    private String code;
    private String name;
    private String lastNavDate;
    private Double lastNav;
    private Double estimateNav;
    private Double estimateChangePct;
    private String estimateTime;

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getLastNavDate() {
        return lastNavDate;
    }

    public void setLastNavDate(String lastNavDate) {
        this.lastNavDate = lastNavDate;
    }

    public Double getLastNav() {
        return lastNav;
    }

    public void setLastNav(Double lastNav) {
        this.lastNav = lastNav;
    }

    public Double getEstimateNav() {
        return estimateNav;
    }

    public void setEstimateNav(Double estimateNav) {
        this.estimateNav = estimateNav;
    }

    public Double getEstimateChangePct() {
        return estimateChangePct;
    }

    public void setEstimateChangePct(Double estimateChangePct) {
        this.estimateChangePct = estimateChangePct;
    }

    public String getEstimateTime() {
        return estimateTime;
    }

    public void setEstimateTime(String estimateTime) {
        this.estimateTime = estimateTime;
    }
}
