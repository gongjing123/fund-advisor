package com.fundadvisor.review.dto;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

public class YesterdayTradeReviewResponse {
    private LocalDate reviewDate;
    private String winner;
    private String summaryText;
    private YesterdayTradeReviewSummary humanSummary;
    private YesterdayTradeReviewSummary aiSummary;
    private List<YesterdayTradeReviewItem> itemComparisons = new ArrayList<YesterdayTradeReviewItem>();
    private List<YesterdayTradeReviewItem> humanOnlyItems = new ArrayList<YesterdayTradeReviewItem>();
    private List<YesterdayTradeReviewItem> aiOnlyItems = new ArrayList<YesterdayTradeReviewItem>();

    public LocalDate getReviewDate() { return reviewDate; }
    public void setReviewDate(LocalDate reviewDate) { this.reviewDate = reviewDate; }
    public String getWinner() { return winner; }
    public void setWinner(String winner) { this.winner = winner; }
    public String getSummaryText() { return summaryText; }
    public void setSummaryText(String summaryText) { this.summaryText = summaryText; }
    public YesterdayTradeReviewSummary getHumanSummary() { return humanSummary; }
    public void setHumanSummary(YesterdayTradeReviewSummary humanSummary) { this.humanSummary = humanSummary; }
    public YesterdayTradeReviewSummary getAiSummary() { return aiSummary; }
    public void setAiSummary(YesterdayTradeReviewSummary aiSummary) { this.aiSummary = aiSummary; }
    public List<YesterdayTradeReviewItem> getItemComparisons() { return itemComparisons; }
    public void setItemComparisons(List<YesterdayTradeReviewItem> itemComparisons) { this.itemComparisons = itemComparisons; }
    public List<YesterdayTradeReviewItem> getHumanOnlyItems() { return humanOnlyItems; }
    public void setHumanOnlyItems(List<YesterdayTradeReviewItem> humanOnlyItems) { this.humanOnlyItems = humanOnlyItems; }
    public List<YesterdayTradeReviewItem> getAiOnlyItems() { return aiOnlyItems; }
    public void setAiOnlyItems(List<YesterdayTradeReviewItem> aiOnlyItems) { this.aiOnlyItems = aiOnlyItems; }
}
