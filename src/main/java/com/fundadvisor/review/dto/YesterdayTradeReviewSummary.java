package com.fundadvisor.review.dto;

public class YesterdayTradeReviewSummary {
    private Integer tradeCount;
    private Integer comparableCount;
    private Integer betterCount;
    private Integer worseCount;
    private Integer flatCount;
    private Double score;

    public Integer getTradeCount() { return tradeCount; }
    public void setTradeCount(Integer tradeCount) { this.tradeCount = tradeCount; }
    public Integer getComparableCount() { return comparableCount; }
    public void setComparableCount(Integer comparableCount) { this.comparableCount = comparableCount; }
    public Integer getBetterCount() { return betterCount; }
    public void setBetterCount(Integer betterCount) { this.betterCount = betterCount; }
    public Integer getWorseCount() { return worseCount; }
    public void setWorseCount(Integer worseCount) { this.worseCount = worseCount; }
    public Integer getFlatCount() { return flatCount; }
    public void setFlatCount(Integer flatCount) { this.flatCount = flatCount; }
    public Double getScore() { return score; }
    public void setScore(Double score) { this.score = score; }
}
