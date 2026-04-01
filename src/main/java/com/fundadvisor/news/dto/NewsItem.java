package com.fundadvisor.news.dto;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class NewsItem {
    private String title;
    private String summary;
    private LocalDateTime publishedAt;
    private String source;
    private String url;
    private List<String> relatedCodes = new ArrayList<String>();
    private String sentiment = "neutral";

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public LocalDateTime getPublishedAt() { return publishedAt; }
    public void setPublishedAt(LocalDateTime publishedAt) { this.publishedAt = publishedAt; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getUrl() { return url; }
    public void setUrl(String url) { this.url = url; }
    public List<String> getRelatedCodes() { return relatedCodes; }
    public void setRelatedCodes(List<String> relatedCodes) { this.relatedCodes = relatedCodes; }
    public String getSentiment() { return sentiment; }
    public void setSentiment(String sentiment) { this.sentiment = sentiment; }
}
