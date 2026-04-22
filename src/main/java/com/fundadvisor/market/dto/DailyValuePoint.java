package com.fundadvisor.market.dto;

import java.time.LocalDate;

public class DailyValuePoint {
    private LocalDate date;
    private Double value;

    public DailyValuePoint() {
    }

    public DailyValuePoint(LocalDate date, Double value) {
        this.date = date;
        this.value = value;
    }

    public LocalDate getDate() {
        return date;
    }

    public void setDate(LocalDate date) {
        this.date = date;
    }

    public Double getValue() {
        return value;
    }

    public void setValue(Double value) {
        this.value = value;
    }
}
