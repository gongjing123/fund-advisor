package com.fundadvisor.position.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

public class PositionResponse {
    private Long id;
    private String assetType;
    private String market;
    private String code;
    private String name;
    private String currency;
    private Double units;
    private Double avgCost;
    private Double amount;
    private LocalDate lastBuyDate;
    private String notes;
    private String sectorBoard;
    private Double sectorBoardChangePct;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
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
    public String getSectorBoard() { return sectorBoard; }
    public void setSectorBoard(String sectorBoard) { this.sectorBoard = sectorBoard; }
    public Double getSectorBoardChangePct() { return sectorBoardChangePct; }
    public void setSectorBoardChangePct(Double sectorBoardChangePct) { this.sectorBoardChangePct = sectorBoardChangePct; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
