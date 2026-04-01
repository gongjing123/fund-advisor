package com.fundadvisor.sim.dto;

public class SimRunStartResponse {
    private String status;
    private Long runId;

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public Long getRunId() { return runId; }
    public void setRunId(Long runId) { this.runId = runId; }
}
