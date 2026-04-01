package com.fundadvisor.market.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("cn_fund_estimate_samples")
public class CnFundEstimateSampleEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("fund_code")
    private String fundCode;

    @TableField("fund_name")
    private String fundName;

    @TableField("trade_date")
    private LocalDate tradeDate;

    @TableField("estimate_time")
    private LocalDateTime estimateTime;

    @TableField("estimate_nav")
    private Double estimateNav;

    @TableField("estimate_change_pct")
    private Double estimateChangePct;

    @TableField("last_nav")
    private Double lastNav;

    @TableField("last_nav_date")
    private LocalDate lastNavDate;

    private String source;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getFundCode() { return fundCode; }
    public void setFundCode(String fundCode) { this.fundCode = fundCode; }
    public String getFundName() { return fundName; }
    public void setFundName(String fundName) { this.fundName = fundName; }
    public LocalDate getTradeDate() { return tradeDate; }
    public void setTradeDate(LocalDate tradeDate) { this.tradeDate = tradeDate; }
    public LocalDateTime getEstimateTime() { return estimateTime; }
    public void setEstimateTime(LocalDateTime estimateTime) { this.estimateTime = estimateTime; }
    public Double getEstimateNav() { return estimateNav; }
    public void setEstimateNav(Double estimateNav) { this.estimateNav = estimateNav; }
    public Double getEstimateChangePct() { return estimateChangePct; }
    public void setEstimateChangePct(Double estimateChangePct) { this.estimateChangePct = estimateChangePct; }
    public Double getLastNav() { return lastNav; }
    public void setLastNav(Double lastNav) { this.lastNav = lastNav; }
    public LocalDate getLastNavDate() { return lastNavDate; }
    public void setLastNavDate(LocalDate lastNavDate) { this.lastNavDate = lastNavDate; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
