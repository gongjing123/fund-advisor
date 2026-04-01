package com.fundadvisor.news.dto;

import java.util.ArrayList;
import java.util.List;

public class NewsResponse {
    private List<NewsItem> marketNews = new ArrayList<NewsItem>();
    private List<NewsItem> positionNews = new ArrayList<NewsItem>();

    public List<NewsItem> getMarketNews() {
        return marketNews;
    }

    public void setMarketNews(List<NewsItem> marketNews) {
        this.marketNews = marketNews;
    }

    public List<NewsItem> getPositionNews() {
        return positionNews;
    }

    public void setPositionNews(List<NewsItem> positionNews) {
        this.positionNews = positionNews;
    }
}
