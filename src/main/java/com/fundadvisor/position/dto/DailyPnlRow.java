package com.fundadvisor.position.dto;

import java.time.LocalDate;

public class DailyPnlRow {
    private LocalDate date;
    private Double dailyPnl;
    private Double units;
    private Double currentValue;
    private Double previousValue;

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public Double getDailyPnl() {
        return dailyPnl;
    }

    public void setDailyPnl(Double dailyPnl) {
        this.dailyPnl = dailyPnl;
    }

    public Double getUnits() {
        return units;
    }

    public void setUnits(Double units) {
        this.units = units;
    }

    public Double getCurrentValue() {
        return currentValue;
    }

    public void setCurrentValue(Double currentValue) {
        this.currentValue = currentValue;
    }

    public Double getPreviousValue() {
        return previousValue;
    }

    public void setPreviousValue(Double previousValue) {
        this.previousValue = previousValue;
    }
}
