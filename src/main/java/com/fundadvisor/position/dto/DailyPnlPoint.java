package com.fundadvisor.position.dto;

import java.time.LocalDate;

public class DailyPnlPoint {
    private LocalDate date;
    private Double value;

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
