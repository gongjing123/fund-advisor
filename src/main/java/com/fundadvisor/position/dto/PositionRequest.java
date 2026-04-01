package com.fundadvisor.position.dto;

import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import javax.validation.constraints.Positive;
import javax.validation.constraints.PositiveOrZero;
import javax.validation.constraints.Size;
import java.time.LocalDate;

public class PositionRequest {
    @Size(max = 32)
    private String assetType;

    private String market;

    @NotBlank
    @Size(min = 1, max = 32)
    private String code;

    @Size(max = 128)
    private String name = "";

    private String currency;

    @NotNull
    @Positive
    private Double units;

    @NotNull
    @Positive
    private Double avgCost;

    @PositiveOrZero
    private Double amount;
    private LocalDate lastBuyDate;
    private String notes;

    public String getAssetType() { return assetType; }
    public void setAssetType(String assetType) { this.assetType = assetType; }
    public String getMarket() { return market; }
    public void setMarket(String market) { this.market = market; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Double getUnits() { return units; }
    public void setUnits(Double units) { this.units = units; }
    public Double getAvgCost() { return avgCost; }
    public void setAvgCost(Double avgCost) { this.avgCost = avgCost; }
    public Double getAmount() { return amount; }
    public void setAmount(Double amount) { this.amount = amount; }
    public Double getRecordedAmount() { return amount; }
    public void setRecordedAmount(Double recordedAmount) { this.amount = recordedAmount; }
    public LocalDate getLastBuyDate() { return lastBuyDate; }
    public void setLastBuyDate(LocalDate lastBuyDate) { this.lastBuyDate = lastBuyDate; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
}
