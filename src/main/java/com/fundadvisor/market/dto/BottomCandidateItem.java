package com.fundadvisor.market.dto;

import com.fundadvisor.news.dto.NewsItem;

import java.util.ArrayList;
import java.util.List;

public class BottomCandidateItem {
    private Integer rank;
    private String code;
    private String name;
    private String market;
    private String assetType;
    private String assetTag;
    private Double latestPrice;
    private String estimateTime;
    private Integer consecutiveDownDays;
    private Double drop5d;
    private Double drop10d;
    private Double drop20d;
    private Double downScore;
    private Integer bullishNewsCount;
    private Integer policyNewsCount;
    private List<NewsItem> matchedNews = new ArrayList<NewsItem>();
    private Double aiScore;
    private String aiVerdict;
    private String aiReason;
    private String riskNote;
    private String timingNote;
    private String newsSummary;
    private boolean rulesOnly;

    public Integer getRank() {
        return rank;
    }

    public void setRank(Integer rank) {
        this.rank = rank;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getMarket() {
        return market;
    }

    public void setMarket(String market) {
        this.market = market;
    }

    public String getAssetType() {
        return assetType;
    }

    public void setAssetType(String assetType) {
        this.assetType = assetType;
    }

    public String getAssetTag() {
        return assetTag;
    }

    public void setAssetTag(String assetTag) {
        this.assetTag = assetTag;
    }

    public Double getLatestPrice() {
        return latestPrice;
    }

    public void setLatestPrice(Double latestPrice) {
        this.latestPrice = latestPrice;
    }

    public String getEstimateTime() {
        return estimateTime;
    }

    public void setEstimateTime(String estimateTime) {
        this.estimateTime = estimateTime;
    }

    public Integer getConsecutiveDownDays() {
        return consecutiveDownDays;
    }

    public void setConsecutiveDownDays(Integer consecutiveDownDays) {
        this.consecutiveDownDays = consecutiveDownDays;
    }

    public Double getDrop5d() {
        return drop5d;
    }

    public void setDrop5d(Double drop5d) {
        this.drop5d = drop5d;
    }

    public Double getDrop10d() {
        return drop10d;
    }

    public void setDrop10d(Double drop10d) {
        this.drop10d = drop10d;
    }

    public Double getDrop20d() {
        return drop20d;
    }

    public void setDrop20d(Double drop20d) {
        this.drop20d = drop20d;
    }

    public Double getDownScore() {
        return downScore;
    }

    public void setDownScore(Double downScore) {
        this.downScore = downScore;
    }

    public Integer getBullishNewsCount() {
        return bullishNewsCount;
    }

    public void setBullishNewsCount(Integer bullishNewsCount) {
        this.bullishNewsCount = bullishNewsCount;
    }

    public Integer getPolicyNewsCount() {
        return policyNewsCount;
    }

    public void setPolicyNewsCount(Integer policyNewsCount) {
        this.policyNewsCount = policyNewsCount;
    }

    public List<NewsItem> getMatchedNews() {
        return matchedNews;
    }

    public void setMatchedNews(List<NewsItem> matchedNews) {
        this.matchedNews = matchedNews;
    }

    public Double getAiScore() {
        return aiScore;
    }

    public void setAiScore(Double aiScore) {
        this.aiScore = aiScore;
    }

    public String getAiVerdict() {
        return aiVerdict;
    }

    public void setAiVerdict(String aiVerdict) {
        this.aiVerdict = aiVerdict;
    }

    public String getAiReason() {
        return aiReason;
    }

    public void setAiReason(String aiReason) {
        this.aiReason = aiReason;
    }

    public String getRiskNote() {
        return riskNote;
    }

    public void setRiskNote(String riskNote) {
        this.riskNote = riskNote;
    }

    public String getTimingNote() {
        return timingNote;
    }

    public void setTimingNote(String timingNote) {
        this.timingNote = timingNote;
    }

    public String getNewsSummary() {
        return newsSummary;
    }

    public void setNewsSummary(String newsSummary) {
        this.newsSummary = newsSummary;
    }

    public boolean isRulesOnly() {
        return rulesOnly;
    }

    public void setRulesOnly(boolean rulesOnly) {
        this.rulesOnly = rulesOnly;
    }
}
