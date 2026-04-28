package com.fundadvisor.market.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.time.LocalDateTime;

public class SnapshotItem {
    private Long positionId;
    private String code;
    private String name;
    private String assetType;
    private String market;
    private String currency;
    private Double latestPriceOrNav;
    @JsonProperty("last_nav")
    private Double lastNav;
    @JsonProperty("last_nav_change_pct")
    private Double lastNavChangePct;
    @JsonProperty("last_nav_date")
    private String lastNavDate;
    private Double dayChangePct;
    private Double avgCost;
    private Double units;
    private Double positionAmount;
    private Double positionPnl;
    private Double positionReturnPct;
    private Double dayProfit;
    @JsonProperty("return_1w")
    private Double return1w;
    @JsonProperty("return_1m")
    private Double return1m;
    @JsonProperty("return_3m")
    private Double return3m;
    @JsonProperty("return_6m")
    private Double return6m;
    @JsonProperty("return_1y")
    private Double return1y;
    private String sectorBoard;
    private String dataSource;
    private String valueType;
    private String changeType;
    private String displayValueLabel;
    private String displayChangeLabel;
    private String dataSourceLabel;
    private String dataDisclaimer;
    private String referenceDate;
    private Boolean possiblyDelayed;
    private Boolean pricingUsableForTrade;
    private String dataQuality;
    private LocalDateTime updatedAt;

    public Long getPositionId() { return positionId; }
    public void setPositionId(Long positionId) { this.positionId = positionId; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAssetType() { return assetType; }
    public void setAssetType(String assetType) { this.assetType = assetType; }
    public String getMarket() { return market; }
    public void setMarket(String market) { this.market = market; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public Double getLatestPriceOrNav() { return latestPriceOrNav; }
    public void setLatestPriceOrNav(Double latestPriceOrNav) { this.latestPriceOrNav = latestPriceOrNav; }
    public Double getLastNav() { return lastNav; }
    public void setLastNav(Double lastNav) { this.lastNav = lastNav; }
    public Double getLastNavChangePct() { return lastNavChangePct; }
    public void setLastNavChangePct(Double lastNavChangePct) { this.lastNavChangePct = lastNavChangePct; }
    public String getLastNavDate() { return lastNavDate; }
    public void setLastNavDate(String lastNavDate) { this.lastNavDate = lastNavDate; }
    public Double getDayChangePct() { return dayChangePct; }
    public void setDayChangePct(Double dayChangePct) { this.dayChangePct = dayChangePct; }
    public Double getAvgCost() { return avgCost; }
    public void setAvgCost(Double avgCost) { this.avgCost = avgCost; }
    public Double getUnits() { return units; }
    public void setUnits(Double units) { this.units = units; }
    public Double getPositionAmount() { return positionAmount; }
    public void setPositionAmount(Double positionAmount) { this.positionAmount = positionAmount; }
    public Double getPositionPnl() { return positionPnl; }
    public void setPositionPnl(Double positionPnl) { this.positionPnl = positionPnl; }
    public Double getPositionReturnPct() { return positionReturnPct; }
    public void setPositionReturnPct(Double positionReturnPct) { this.positionReturnPct = positionReturnPct; }
    public Double getDayProfit() { return dayProfit; }
    public void setDayProfit(Double dayProfit) { this.dayProfit = dayProfit; }
    public Double getReturn1w() { return return1w; }
    public void setReturn1w(Double return1w) { this.return1w = return1w; }
    public Double getReturn1m() { return return1m; }
    public void setReturn1m(Double return1m) { this.return1m = return1m; }
    public Double getReturn3m() { return return3m; }
    public void setReturn3m(Double return3m) { this.return3m = return3m; }
    public Double getReturn6m() { return return6m; }
    public void setReturn6m(Double return6m) { this.return6m = return6m; }
    public Double getReturn1y() { return return1y; }
    public void setReturn1y(Double return1y) { this.return1y = return1y; }
    public String getSectorBoard() { return sectorBoard; }
    public void setSectorBoard(String sectorBoard) { this.sectorBoard = sectorBoard; }
    public String getDataSource() { return dataSource; }
    public void setDataSource(String dataSource) { this.dataSource = dataSource; }
    public String getValueType() { return valueType; }
    public void setValueType(String valueType) { this.valueType = valueType; }
    public String getChangeType() { return changeType; }
    public void setChangeType(String changeType) { this.changeType = changeType; }
    public String getDisplayValueLabel() { return displayValueLabel; }
    public void setDisplayValueLabel(String displayValueLabel) { this.displayValueLabel = displayValueLabel; }
    public String getDisplayChangeLabel() { return displayChangeLabel; }
    public void setDisplayChangeLabel(String displayChangeLabel) { this.displayChangeLabel = displayChangeLabel; }
    public String getDataSourceLabel() { return dataSourceLabel; }
    public void setDataSourceLabel(String dataSourceLabel) { this.dataSourceLabel = dataSourceLabel; }
    public String getDataDisclaimer() { return dataDisclaimer; }
    public void setDataDisclaimer(String dataDisclaimer) { this.dataDisclaimer = dataDisclaimer; }
    public String getReferenceDate() { return referenceDate; }
    public void setReferenceDate(String referenceDate) { this.referenceDate = referenceDate; }
    public Boolean getPossiblyDelayed() { return possiblyDelayed; }
    public void setPossiblyDelayed(Boolean possiblyDelayed) { this.possiblyDelayed = possiblyDelayed; }
    public Boolean getPricingUsableForTrade() { return pricingUsableForTrade; }
    public void setPricingUsableForTrade(Boolean pricingUsableForTrade) { this.pricingUsableForTrade = pricingUsableForTrade; }
    public String getDataQuality() { return dataQuality; }
    public void setDataQuality(String dataQuality) { this.dataQuality = dataQuality; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
