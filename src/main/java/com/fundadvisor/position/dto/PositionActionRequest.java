package com.fundadvisor.position.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Positive;
import java.time.LocalDate;

public class PositionActionRequest {
    @NotBlank
    private String action;

    @Positive
    private Double units;

    @Positive
    private Double price;

    private LocalDate tradeDate;
    private String notes;

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }
    public Double getUnits() { return units; }
    public void setUnits(Double units) { this.units = units; }
    public Double getPrice() { return price; }
    public void setPrice(Double price) { this.price = price; }
    public LocalDate getTradeDate() { return tradeDate; }
    public void setTradeDate(LocalDate tradeDate) { this.tradeDate = tradeDate; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
