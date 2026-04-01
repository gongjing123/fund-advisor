package com.fundadvisor.sim.dto;

public class SimResetResponse {
    private String status;
    private boolean cleared;

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public boolean isCleared() { return cleared; }
    public void setCleared(boolean cleared) { this.cleared = cleared; }
}
