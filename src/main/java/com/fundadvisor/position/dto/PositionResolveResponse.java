package com.fundadvisor.position.dto;

public class PositionResolveResponse {
    private String code;
    private String name;
    private String assetType;
    private String market;
    private String currency;
    private boolean found;
    private String message;

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getAssetType() { return assetType; }
    public void setAssetType(String assetType) { this.assetType = assetType; }
    public String getMarket() { return market; }
    public void setMarket(String market) { this.market = market; }
    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }
    public boolean isFound() { return found; }
    public void setFound(boolean found) { this.found = found; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
}
