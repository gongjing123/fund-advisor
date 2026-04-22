package com.fundadvisor.market.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class BottomCandidatesResponse {
    private LocalDateTime updatedAt;
    private boolean aiEnabled;
    private boolean rulesOnly;
    private String message;
    private List<BottomCandidateItem> items = new ArrayList<BottomCandidateItem>();

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }

    public boolean isAiEnabled() {
        return aiEnabled;
    }

    public void setAiEnabled(boolean aiEnabled) {
        this.aiEnabled = aiEnabled;
    }

    public boolean isRulesOnly() {
        return rulesOnly;
    }

    public void setRulesOnly(boolean rulesOnly) {
        this.rulesOnly = rulesOnly;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public List<BottomCandidateItem> getItems() {
        return items;
    }

    public void setItems(List<BottomCandidateItem> items) {
        this.items = items;
    }
}
