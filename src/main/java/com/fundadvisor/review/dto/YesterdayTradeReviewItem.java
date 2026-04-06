package com.fundadvisor.review.dto;

public class YesterdayTradeReviewItem {
    private String code;
    private String name;
    private String market;
    private String assetType;
    private String humanAction;
    private Double humanTradePrice;
    private Double humanScorePct;
    private String aiAction;
    private Double aiTradePrice;
    private Double aiScorePct;
    private String winner;
    private String comment;
    private Boolean comparable;

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getMarket() { return market; }
    public void setMarket(String market) { this.market = market; }
    public String getAssetType() { return assetType; }
    public void setAssetType(String assetType) { this.assetType = assetType; }
    public String getHumanAction() { return humanAction; }
    public void setHumanAction(String humanAction) { this.humanAction = humanAction; }
    public Double getHumanTradePrice() { return humanTradePrice; }
    public void setHumanTradePrice(Double humanTradePrice) { this.humanTradePrice = humanTradePrice; }
    public Double getHumanScorePct() { return humanScorePct; }
    public void setHumanScorePct(Double humanScorePct) { this.humanScorePct = humanScorePct; }
    public String getAiAction() { return aiAction; }
    public void setAiAction(String aiAction) { this.aiAction = aiAction; }
    public Double getAiTradePrice() { return aiTradePrice; }
    public void setAiTradePrice(Double aiTradePrice) { this.aiTradePrice = aiTradePrice; }
    public Double getAiScorePct() { return aiScorePct; }
    public void setAiScorePct(Double aiScorePct) { this.aiScorePct = aiScorePct; }
    public String getWinner() { return winner; }
    public void setWinner(String winner) { this.winner = winner; }
    public String getComment() { return comment; }
    public void setComment(String comment) { this.comment = comment; }
    public Boolean getComparable() { return comparable; }
    public void setComparable(Boolean comparable) { this.comparable = comparable; }
}
