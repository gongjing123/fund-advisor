package com.fundadvisor.market.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class DailyLeadersResponse {
    private List<DailyLeaderItem> gainers = new ArrayList<DailyLeaderItem>();
    private List<DailyLeaderItem> losers = new ArrayList<DailyLeaderItem>();
    private LocalDateTime updatedAt;

    public List<DailyLeaderItem> getGainers() {
        return gainers;
    }

    public void setGainers(List<DailyLeaderItem> gainers) {
        this.gainers = gainers;
    }

    public List<DailyLeaderItem> getLosers() {
        return losers;
    }

    public void setLosers(List<DailyLeaderItem> losers) {
        this.losers = losers;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
