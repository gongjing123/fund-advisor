package com.fundadvisor.market.dto;

public class SectorOverviewItem {
    private String name;
    private String code;
    private String group;
    private Double changePct;
    private Integer consecutiveRiseDays;

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getGroup() {
        return group;
    }

    public void setGroup(String group) {
        this.group = group;
    }

    public Double getChangePct() {
        return changePct;
    }

    public void setChangePct(Double changePct) {
        this.changePct = changePct;
    }

    public Integer getConsecutiveRiseDays() {
        return consecutiveRiseDays;
    }

    public void setConsecutiveRiseDays(Integer consecutiveRiseDays) {
        this.consecutiveRiseDays = consecutiveRiseDays;
    }
}
