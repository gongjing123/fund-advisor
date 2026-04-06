package com.fundadvisor.sim.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import java.time.LocalDate;
import java.time.LocalDateTime;

@TableName("sim_accounts")
public class SimAccountEntity {
    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("user_id")
    private Long userId;

    @TableField("initial_principal")
    private Double initialPrincipal;

    @TableField("starting_asset")
    private Double startingAsset;

    @TableField("cash_balance")
    private Double cashBalance;

    private String status;

    @TableField("source_position_snapshot_json")
    private String sourcePositionSnapshotJson;

    @TableField("last_run_date")
    private LocalDate lastRunDate;

    @TableField(value = "created_at", fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(value = "updated_at", fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getUserId() { return userId; }
    public void setUserId(Long userId) { this.userId = userId; }
    public Double getInitialPrincipal() { return initialPrincipal; }
    public void setInitialPrincipal(Double initialPrincipal) { this.initialPrincipal = initialPrincipal; }
    public Double getStartingAsset() { return startingAsset; }
    public void setStartingAsset(Double startingAsset) { this.startingAsset = startingAsset; }
    public Double getCashBalance() { return cashBalance; }
    public void setCashBalance(Double cashBalance) { this.cashBalance = cashBalance; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getSourcePositionSnapshotJson() { return sourcePositionSnapshotJson; }
    public void setSourcePositionSnapshotJson(String sourcePositionSnapshotJson) { this.sourcePositionSnapshotJson = sourcePositionSnapshotJson; }
    public LocalDate getLastRunDate() { return lastRunDate; }
    public void setLastRunDate(LocalDate lastRunDate) { this.lastRunDate = lastRunDate; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
