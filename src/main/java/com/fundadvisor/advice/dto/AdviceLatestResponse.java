package com.fundadvisor.advice.dto;

public class AdviceLatestResponse {
    private boolean available;
    private DailyAdviceResult result;

    public boolean isAvailable() { return available; }
    public void setAvailable(boolean available) { this.available = available; }
    public DailyAdviceResult getResult() { return result; }
    public void setResult(DailyAdviceResult result) { this.result = result; }
}
