package com.fundadvisor.market.dto;

import java.util.ArrayList;
import java.util.List;

public class SnapshotResponse {
    private List<SnapshotItem> items = new ArrayList<SnapshotItem>();

    public List<SnapshotItem> getItems() {
        return items;
    }

    public void setItems(List<SnapshotItem> items) {
        this.items = items;
    }
}
