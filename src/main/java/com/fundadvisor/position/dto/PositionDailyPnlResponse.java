package com.fundadvisor.position.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class PositionDailyPnlResponse {
    private Long positionId;
    private String code;
    private String name;
    private String assetType;
    private String market;
    private String currency;
    private LocalDate accurateFrom;
    private LocalDate accurateTo;
    private String rangeNote;
    private List<DailyPnlPoint> series = new ArrayList<DailyPnlPoint>();
    private List<DailyPnlRow> rows = new ArrayList<DailyPnlRow>();

    public Long getPositionId() {
        return positionId;
    }

    public void setPositionId(Long positionId) {
        this.positionId = positionId;
    }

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

    public String getAssetType() {
        return assetType;
    }

    public void setAssetType(String assetType) {
        this.assetType = assetType;
    }

    public String getMarket() {
        return market;
    }

    public void setMarket(String market) {
        this.market = market;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public LocalDate getAccurateFrom() {
        return accurateFrom;
    }

    public void setAccurateFrom(LocalDate accurateFrom) {
        this.accurateFrom = accurateFrom;
    }

    public LocalDate getAccurateTo() {
        return accurateTo;
    }

    public void setAccurateTo(LocalDate accurateTo) {
        this.accurateTo = accurateTo;
    }

    public String getRangeNote() {
        return rangeNote;
    }

    public void setRangeNote(String rangeNote) {
        this.rangeNote = rangeNote;
    }

    public List<DailyPnlPoint> getSeries() {
        return series;
    }

    public void setSeries(List<DailyPnlPoint> series) {
        this.series = series;
    }

    public List<DailyPnlRow> getRows() {
        return rows;
    }

    public void setRows(List<DailyPnlRow> rows) {
        this.rows = rows;
    }
}
