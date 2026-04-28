package com.fundadvisor.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@ConfigurationProperties(prefix = "app")
public class AppProperties {
    private String projectName = "Fund Advisor";
    private String jwtSecretKey = "change-me-in-production";
    private long accessTokenExpireMinutes = 10080;
    private String allowedOrigins = "http://localhost:5173,http://127.0.0.1:5173";
    private String llmProvider = "openai";
    private String openaiApiKey = "";
    private String openaiBaseUrl = "";
    private String openaiModel = "gpt-5";
    private String anthropicApiKey = "";
    private int llmTimeoutSeconds = 1800;
    private String tavilyApiKey = "";

    // ── 数据源 URL 配置 ──
    // CN 基金实时估值
    private String cnFundEstimateUrl = "https://fundgz.1234567.com.cn/js/{code}.js";
    // CN 基金历史净值（pingzhongdata）
    private String cnFundHistoryUrl = "https://fund.eastmoney.com/pingzhongdata/{code}.js";
    // CN 基金代码搜索
    private String cnFundCodeSearchUrl = "https://fund.eastmoney.com/js/fundcode_search.js";
    // CN 基金/ETF 实时行情
    private String cnQuoteUrl = "https://push2.eastmoney.com/api/qt/stock/get";
    // CN 基金/ETF K线历史
    private String cnKlineUrl = "https://push2his.eastmoney.com/api/qt/stock/kline/get";
    // CN 基金排行榜
    private String cnFundRankUrl = "https://push2.eastmoney.com/api/qt/clist/get";
    // CN 基金 Referer
    private String cnFundReferer = "https://fund.eastmoney.com/";
    // US ETF 行情（Yahoo Finance）
    private String usMarketUrl = "https://query1.finance.yahoo.com/v8/finance/chart/{code}";
    // 新闻 - 财联社
    private String newsClsUrl = "https://www.cls.cn/nodeapi/telegraphList";
    // 新闻 - Tavily 搜索
    private String newsTavilyUrl = "https://api.tavily.com/search";
    // LLM - Anthropic API
    private String anthropicBaseUrl = "https://api.anthropic.com/v1/messages";

    private boolean cnFundEstimateSamplingEnabled = true;
    private int cnFundEstimateSamplingIntervalSeconds = 60;
    private int cnFundEstimateSamplingRetentionDays = 7;
    private String cnFundEstimateSamplingZoneId = "Asia/Shanghai";
    private boolean cnFundEstimateFullMarketSamplingEnabled = false;
    private int cnFundEstimateFullMarketSamplingLimit = 3000;

    public String getProjectName() { return projectName; }
    public void setProjectName(String projectName) { this.projectName = projectName; }
    public String getJwtSecretKey() { return jwtSecretKey; }
    public void setJwtSecretKey(String jwtSecretKey) { this.jwtSecretKey = jwtSecretKey; }
    public long getAccessTokenExpireMinutes() { return accessTokenExpireMinutes; }
    public void setAccessTokenExpireMinutes(long accessTokenExpireMinutes) { this.accessTokenExpireMinutes = accessTokenExpireMinutes; }
    public String getAllowedOrigins() { return allowedOrigins; }
    public void setAllowedOrigins(String allowedOrigins) { this.allowedOrigins = allowedOrigins; }
    public String getLlmProvider() { return llmProvider; }
    public void setLlmProvider(String llmProvider) { this.llmProvider = llmProvider; }
    public String getOpenaiApiKey() { return openaiApiKey; }
    public void setOpenaiApiKey(String openaiApiKey) { this.openaiApiKey = openaiApiKey; }
    public String getOpenaiBaseUrl() { return openaiBaseUrl; }
    public void setOpenaiBaseUrl(String openaiBaseUrl) { this.openaiBaseUrl = openaiBaseUrl; }
    public String getOpenaiModel() { return openaiModel; }
    public void setOpenaiModel(String openaiModel) { this.openaiModel = openaiModel; }
    public String getAnthropicApiKey() { return anthropicApiKey; }
    public void setAnthropicApiKey(String anthropicApiKey) { this.anthropicApiKey = anthropicApiKey; }
    public int getLlmTimeoutSeconds() { return llmTimeoutSeconds; }
    public void setLlmTimeoutSeconds(int llmTimeoutSeconds) { this.llmTimeoutSeconds = llmTimeoutSeconds; }
    public String getTavilyApiKey() { return tavilyApiKey; }
    public void setTavilyApiKey(String tavilyApiKey) { this.tavilyApiKey = tavilyApiKey; }
    public String getCnFundEstimateUrl() { return cnFundEstimateUrl; }
    public void setCnFundEstimateUrl(String cnFundEstimateUrl) { this.cnFundEstimateUrl = cnFundEstimateUrl; }
    public String getCnFundHistoryUrl() { return cnFundHistoryUrl; }
    public void setCnFundHistoryUrl(String cnFundHistoryUrl) { this.cnFundHistoryUrl = cnFundHistoryUrl; }
    public String getCnFundCodeSearchUrl() { return cnFundCodeSearchUrl; }
    public void setCnFundCodeSearchUrl(String cnFundCodeSearchUrl) { this.cnFundCodeSearchUrl = cnFundCodeSearchUrl; }
    public String getCnQuoteUrl() { return cnQuoteUrl; }
    public void setCnQuoteUrl(String cnQuoteUrl) { this.cnQuoteUrl = cnQuoteUrl; }
    public String getCnKlineUrl() { return cnKlineUrl; }
    public void setCnKlineUrl(String cnKlineUrl) { this.cnKlineUrl = cnKlineUrl; }
    public String getCnFundRankUrl() { return cnFundRankUrl; }
    public void setCnFundRankUrl(String cnFundRankUrl) { this.cnFundRankUrl = cnFundRankUrl; }
    public String getCnFundReferer() { return cnFundReferer; }
    public void setCnFundReferer(String cnFundReferer) { this.cnFundReferer = cnFundReferer; }
    public String getUsMarketUrl() { return usMarketUrl; }
    public void setUsMarketUrl(String usMarketUrl) { this.usMarketUrl = usMarketUrl; }
    public String getNewsClsUrl() { return newsClsUrl; }
    public void setNewsClsUrl(String newsClsUrl) { this.newsClsUrl = newsClsUrl; }
    public String getNewsTavilyUrl() { return newsTavilyUrl; }
    public void setNewsTavilyUrl(String newsTavilyUrl) { this.newsTavilyUrl = newsTavilyUrl; }
    public String getAnthropicBaseUrl() { return anthropicBaseUrl; }
    public void setAnthropicBaseUrl(String anthropicBaseUrl) { this.anthropicBaseUrl = anthropicBaseUrl; }
    public boolean isCnFundEstimateSamplingEnabled() { return cnFundEstimateSamplingEnabled; }
    public void setCnFundEstimateSamplingEnabled(boolean cnFundEstimateSamplingEnabled) { this.cnFundEstimateSamplingEnabled = cnFundEstimateSamplingEnabled; }
    public int getCnFundEstimateSamplingIntervalSeconds() { return cnFundEstimateSamplingIntervalSeconds; }
    public void setCnFundEstimateSamplingIntervalSeconds(int cnFundEstimateSamplingIntervalSeconds) { this.cnFundEstimateSamplingIntervalSeconds = cnFundEstimateSamplingIntervalSeconds; }
    public int getCnFundEstimateSamplingRetentionDays() { return cnFundEstimateSamplingRetentionDays; }
    public void setCnFundEstimateSamplingRetentionDays(int cnFundEstimateSamplingRetentionDays) { this.cnFundEstimateSamplingRetentionDays = cnFundEstimateSamplingRetentionDays; }
    public String getCnFundEstimateSamplingZoneId() { return cnFundEstimateSamplingZoneId; }
    public void setCnFundEstimateSamplingZoneId(String cnFundEstimateSamplingZoneId) { this.cnFundEstimateSamplingZoneId = cnFundEstimateSamplingZoneId; }
    public boolean isCnFundEstimateFullMarketSamplingEnabled() { return cnFundEstimateFullMarketSamplingEnabled; }
    public void setCnFundEstimateFullMarketSamplingEnabled(boolean cnFundEstimateFullMarketSamplingEnabled) { this.cnFundEstimateFullMarketSamplingEnabled = cnFundEstimateFullMarketSamplingEnabled; }
    public int getCnFundEstimateFullMarketSamplingLimit() { return cnFundEstimateFullMarketSamplingLimit; }
    public void setCnFundEstimateFullMarketSamplingLimit(int cnFundEstimateFullMarketSamplingLimit) { this.cnFundEstimateFullMarketSamplingLimit = cnFundEstimateFullMarketSamplingLimit; }

    public List<String> getAllowedOriginList() {
        if (allowedOrigins == null || allowedOrigins.trim().isEmpty()) {
            return new ArrayList<String>();
        }
        List<String> values = new ArrayList<String>();
        for (String item : Arrays.asList(allowedOrigins.split(","))) {
            String value = item == null ? "" : item.trim();
            if (!value.isEmpty()) {
                values.add(value);
            }
        }
        return values;
    }
}
