package com.fundadvisor.market.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class SectorOverviewResponse {
    private List<SectorOverviewItem> items = new ArrayList<SectorOverviewItem>();
    private LocalDateTime updatedAt;

    public List<SectorOverviewItem> getItems() {
        return items;
    }

    public void setItems(List<SectorOverviewItem> items) {
        this.items = items;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
