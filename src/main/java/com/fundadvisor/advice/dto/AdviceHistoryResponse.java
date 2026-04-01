package com.fundadvisor.advice.dto;

import java.util.ArrayList;
import java.util.List;

public class AdviceHistoryResponse {
    private List<AdviceHistoryItem> items = new ArrayList<AdviceHistoryItem>();

    public List<AdviceHistoryItem> getItems() { return items; }
    public void setItems(List<AdviceHistoryItem> items) { this.items = items; }
}
