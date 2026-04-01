package com.fundadvisor.market.dto;

import java.util.ArrayList;
import java.util.List;

public class CnFundTrendResponse {
    private String code;
    private String name;
    private String tradeDate;
    private String lastNavDate;
    private Double lastNav;
    private Double estimateNav;
    private String estimateTime;
    private Double estimateChangePct;
    private String marketStatus;
    private boolean intradayAvailable;
    private Integer intradaySampleCount;
    private List<CnFundTrendPoint> intradayPoints = new ArrayList<CnFundTrendPoint>();
    private List<CnFundTrendPoint> historyPoints = new ArrayList<CnFundTrendPoint>();
    private List<CnFundTrendPoint> points = new ArrayList<CnFundTrendPoint>();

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

    public String getTradeDate() {
        return tradeDate;
    }

    public void setTradeDate(String tradeDate) {
        this.tradeDate = tradeDate;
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

    public String getEstimateTime() {
        return estimateTime;
    }

    public void setEstimateTime(String estimateTime) {
        this.estimateTime = estimateTime;
    }

    public Double getEstimateChangePct() {
        return estimateChangePct;
    }

    public void setEstimateChangePct(Double estimateChangePct) {
        this.estimateChangePct = estimateChangePct;
    }

    public String getMarketStatus() {
        return marketStatus;
    }

    public void setMarketStatus(String marketStatus) {
        this.marketStatus = marketStatus;
    }

    public Integer getIntradaySampleCount() {
        return intradaySampleCount;
    }

    public void setIntradaySampleCount(Integer intradaySampleCount) {
        this.intradaySampleCount = intradaySampleCount;
    }

    public boolean isIntradayAvailable() {
        return intradayAvailable;
    }

    public void setIntradayAvailable(boolean intradayAvailable) {
        this.intradayAvailable = intradayAvailable;
    }

    public List<CnFundTrendPoint> getIntradayPoints() {
        return intradayPoints;
    }

    public void setIntradayPoints(List<CnFundTrendPoint> intradayPoints) {
        this.intradayPoints = intradayPoints;
    }

    public List<CnFundTrendPoint> getHistoryPoints() {
        return historyPoints;
    }

    public void setHistoryPoints(List<CnFundTrendPoint> historyPoints) {
        this.historyPoints = historyPoints;
    }

    public List<CnFundTrendPoint> getPoints() {
        return points;
    }

    public void setPoints(List<CnFundTrendPoint> points) {
        this.points = points;
    }
}
