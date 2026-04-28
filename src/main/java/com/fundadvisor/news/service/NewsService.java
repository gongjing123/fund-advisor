package com.fundadvisor.news.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.config.AppProperties;
import com.fundadvisor.news.dto.NewsItem;
import com.fundadvisor.news.dto.NewsResponse;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.user.entity.UserEntity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.FutureTask;

@Service
public class NewsService {
    private static final Logger log = LoggerFactory.getLogger(NewsService.class);
    private static final List<String> BULLISH_KEYWORDS = Arrays.asList(
            "上涨", "走强", "拉升", "反弹", "回暖", "修复", "创新高", "突破", "增持", "看多", "利好", "超预期", "高增长", "盈利改善", "降准", "降息"
    );
    private static final List<String> BEARISH_KEYWORDS = Arrays.asList(
            "下跌", "走弱", "回落", "跳水", "承压", "回撤", "新低", "减持", "看空", "利空", "低于预期", "亏损", "风险", "波动加大", "违约", "衰退"
    );
    private static final List<String> POLICY_KEYWORDS = Arrays.asList(
            "政策", "扶持", "支持", "鼓励", "提振", "稳增长", "专项", "试点", "改革", "减税", "补贴", "扩内需", "促进消费", "两会", "国常会", "发改委", "证监会", "央行", "财政部", "国务院", "宽松"
    );
    private static final long MARKET_NEWS_CACHE_TTL_MS = Duration.ofSeconds(30L).toMillis();
    private static final long POSITION_NEWS_CACHE_TTL_MS = Duration.ofMinutes(3L).toMillis();
    private final PositionMapper positionMapper;
    private final AppProperties appProperties;
    private final WebClient webClient;
    private final ObjectMapper objectMapper;
    private final Executor newsFetchExecutor;
    private final Map<String, CachedNewsItems> newsCache = new ConcurrentHashMap<String, CachedNewsItems>();

    private static final class CachedNewsItems {
        private final List<NewsItem> items;
        private final long expiresAt;

        private CachedNewsItems(List<NewsItem> items, long expiresAt) {
            this.items = items;
            this.expiresAt = expiresAt;
        }
    }

    public NewsService(PositionMapper positionMapper,
                       AppProperties appProperties,
                       ObjectMapper objectMapper,
                       @Qualifier("newsFetchExecutor") Executor newsFetchExecutor) {
        this.positionMapper = positionMapper;
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.newsFetchExecutor = newsFetchExecutor;
        this.webClient = WebClient.builder()
                .codecs(c -> c.defaultCodecs().maxInMemorySize(5 * 1024 * 1024))
                .build();
    }

    public NewsResponse list(UserEntity user) {
        List<PositionEntity> positions = positionMapper.selectList(new LambdaQueryWrapper<PositionEntity>()
                .eq(PositionEntity::getUserId, user.getId())
                .orderByDesc(PositionEntity::getUpdatedAt));
        return buildNewsResponse(positions);
    }

    public NewsResponse buildNewsResponse(List<PositionEntity> positions) {
        NewsResponse response = new NewsResponse();
        response.setMarketNews(getMarketNews());
        response.setPositionNews(getPositionNews(positions));
        return response;
    }

    /**
     * 获取财联社市场新闻（top 20）
     */
    public List<NewsItem> getMarketNews() {
        CachedNewsItems cached = readCache("market");
        if (cached != null) {
            return copyNewsItems(cached.items);
        }
        List<NewsItem> items = new ArrayList<NewsItem>();
        try {
            String url = appProperties.getNewsClsUrl();
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(20));
            if (body == null) {
                cacheNewsItems("market", items, MARKET_NEWS_CACHE_TTL_MS);
                return items;
            }

            JsonNode root = objectMapper.readTree(body);
            JsonNode data = root.path("data");
            JsonNode rollData = data.path("roll_data");
            if (!rollData.isArray()) {
                rollData = data;
                if (!rollData.isArray()) {
                    cacheNewsItems("market", items, MARKET_NEWS_CACHE_TTL_MS);
                    return items;
                }
            }

            int count = 0;
            for (JsonNode node : rollData) {
                if (count >= 8) break;
                NewsItem item = new NewsItem();
                item.setTitle(truncate(node.path("title").asText(node.path("content").asText("")), 220));
                String summary = node.path("brief").asText(node.path("content").asText(""));
                item.setSummary(truncate(summary, 220));

                long ctime = node.path("ctime").asLong(0);
                if (ctime > 0) {
                    item.setPublishedAt(LocalDateTime.ofInstant(Instant.ofEpochSecond(ctime), ZoneId.of("Asia/Shanghai")));
                }
                item.setSource("CLS");
                item.setSentiment(classifySentiment(item.getTitle(), item.getSummary()));
                item.setRelatedCodes(new ArrayList<String>());
                items.add(item);
                count++;
            }
        } catch (Exception e) {
            log.warn("Failed to get market news from CLS", e);
        }
        cacheNewsItems("market", items, MARKET_NEWS_CACHE_TTL_MS);
        return copyNewsItems(items);
    }

    /**
     * 获取持仓相关新闻（通过Tavily API）
     */
    private List<NewsItem> getPositionNews(List<PositionEntity> positions) {
        String apiKey = appProperties.getTavilyApiKey();
        if (apiKey == null || apiKey.trim().isEmpty() || positions == null || positions.isEmpty()) {
            return new ArrayList<NewsItem>();
        }

        List<NewsItem> allItems = new ArrayList<NewsItem>();
        Set<String> seenTitles = new HashSet<String>();
        int limit = Math.min(positions.size(), 5);
        List<FutureTask<List<NewsItem>>> tasks = new ArrayList<FutureTask<List<NewsItem>>>();

        for (int i = 0; i < limit; i++) {
            final PositionEntity position = positions.get(i);
            FutureTask<List<NewsItem>> task = new FutureTask<List<NewsItem>>(new Callable<List<NewsItem>>() {
                @Override
                public List<NewsItem> call() {
                    return loadPositionNewsForPosition(position, apiKey);
                }
            });
            tasks.add(task);
            newsFetchExecutor.execute(task);
        }

        for (FutureTask<List<NewsItem>> task : tasks) {
            try {
                List<NewsItem> cachedOrFetched = task.get();
                if (cachedOrFetched == null) {
                    continue;
                }
                for (NewsItem item : cachedOrFetched) {
                    String title = item == null ? "" : item.getTitle();
                    if (title.isEmpty() || seenTitles.contains(title)) {
                        continue;
                    }
                    seenTitles.add(title);
                    allItems.add(copyNewsItem(item));
                }
            } catch (Exception e) {
                log.warn("Failed to collect async position news", e);
            }
        }
        return allItems;
    }

    public List<NewsItem> getTopicNews(String name, String code) {
        String apiKey = appProperties.getTavilyApiKey();
        if (apiKey == null || apiKey.trim().isEmpty()) {
            return new ArrayList<NewsItem>();
        }
        return loadTopicNews(name, code, apiKey, "topic:" + safeTrim(code));
    }

    public boolean isBullish(NewsItem item) {
        return item != null && "bullish".equalsIgnoreCase(safeTrim(item.getSentiment()));
    }

    public boolean isPolicySupportive(NewsItem item) {
        if (item == null) {
            return false;
        }
        String text = (safeTrim(item.getTitle()) + " " + safeTrim(item.getSummary())).toLowerCase();
        return scoreKeywords(text, POLICY_KEYWORDS) > 0 && !"bearish".equalsIgnoreCase(safeTrim(item.getSentiment()));
    }

    protected List<NewsItem> loadPositionNewsForPosition(PositionEntity position, String apiKey) {
        if (position == null) {
            return new ArrayList<NewsItem>();
        }
        return loadTopicNews(position.getName(), position.getCode(), apiKey, "position:" + safeTrim(position.getCode()));
    }

    private List<NewsItem> loadTopicNews(String name, String code, String apiKey, String cacheKey) {
        CachedNewsItems cached = readCache(cacheKey);
        if (cached != null) {
            return copyNewsItems(cached.items);
        }
        List<NewsItem> items = new ArrayList<NewsItem>();
        String safeName = safeTrim(name);
        String safeCode = safeTrim(code);
        if ((safeName.isEmpty() && safeCode.isEmpty()) || apiKey == null || apiKey.trim().isEmpty()) {
            cacheNewsItems(cacheKey, items, POSITION_NEWS_CACHE_TTL_MS);
            return items;
        }
        try {
            Map<String, Object> requestBody = new LinkedHashMap<String, Object>();
            requestBody.put("query", buildTopicNewsQuery(safeName, safeCode));
            requestBody.put("search_depth", "basic");
            requestBody.put("topic", "news");
            requestBody.put("max_results", 3);

            String responseBody = webClient.post()
                    .uri(appProperties.getNewsTavilyUrl())
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + apiKey)
                    .bodyValue(objectMapper.writeValueAsString(requestBody))
                    .retrieve().bodyToMono(String.class)
                    .onErrorResume(e -> Mono.empty())
                    .block(Duration.ofSeconds(10));

            if (responseBody != null) {
                JsonNode root = objectMapper.readTree(responseBody);
                JsonNode results = root.path("results");
                if (results.isArray()) {
                    for (JsonNode result : results) {
                        String title = result.path("title").asText("");
                        if (title.isEmpty()) {
                            continue;
                        }

                        NewsItem item = new NewsItem();
                        item.setTitle(title);
                        item.setSummary(truncate(result.path("content").asText(""), 220));
                        item.setUrl(result.path("url").asText(""));
                        item.setSource("Tavily");
                        item.setSentiment(classifySentiment(item.getTitle(), item.getSummary()));
                        item.setRelatedCodes(safeCode.isEmpty() ? new ArrayList<String>() : Collections.singletonList(safeCode));
                        items.add(item);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to get topic news for code={}, name={}", safeCode, safeName, e);
        }
        cacheNewsItems(cacheKey, items, POSITION_NEWS_CACHE_TTL_MS);
        return copyNewsItems(items);
    }

    private CachedNewsItems readCache(String key) {
        CachedNewsItems cached = newsCache.get(key);
        long now = System.currentTimeMillis();
        if (cached == null) {
            return null;
        }
        if (cached.expiresAt < now) {
            newsCache.remove(key);
            return null;
        }
        return cached;
    }

    private void cacheNewsItems(String key, List<NewsItem> items, long ttlMs) {
        newsCache.put(key, new CachedNewsItems(copyNewsItems(items), System.currentTimeMillis() + ttlMs));
    }

    private List<NewsItem> copyNewsItems(List<NewsItem> items) {
        List<NewsItem> copied = new ArrayList<NewsItem>();
        if (items == null) {
            return copied;
        }
        for (NewsItem item : items) {
            if (item != null) {
                copied.add(copyNewsItem(item));
            }
        }
        return copied;
    }

    private NewsItem copyNewsItem(NewsItem source) {
        NewsItem item = new NewsItem();
        item.setTitle(source.getTitle());
        item.setSummary(source.getSummary());
        item.setUrl(source.getUrl());
        item.setPublishedAt(source.getPublishedAt());
        item.setSource(source.getSource());
        item.setSentiment(source.getSentiment());
        item.setRelatedCodes(source.getRelatedCodes() == null ? new ArrayList<String>() : new ArrayList<String>(source.getRelatedCodes()));
        return item;
    }

    private String truncate(String text, int maxLen) {
        if (text == null) return "";
        return text.length() <= maxLen ? text : text.substring(0, maxLen);
    }

    private String classifySentiment(String title, String summary) {
        String text = ((title == null ? "" : title) + " " + (summary == null ? "" : summary)).toLowerCase();
        int bullish = scoreKeywords(text, BULLISH_KEYWORDS);
        int bearish = scoreKeywords(text, BEARISH_KEYWORDS);
        if (bullish >= bearish + 1) {
            return "bullish";
        }
        if (bearish >= bullish + 1) {
            return "bearish";
        }
        return "neutral";
    }

    private int scoreKeywords(String text, List<String> keywords) {
        int score = 0;
        for (String keyword : keywords) {
            if (text.contains(keyword.toLowerCase())) {
                score++;
            }
        }
        return score;
    }

    private String buildTopicNewsQuery(String name, String code) {
        StringBuilder sb = new StringBuilder();
        if (!name.isEmpty()) {
            sb.append(name);
        }
        if (!code.isEmpty()) {
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(code);
        }
        if (sb.length() > 0) {
            sb.append(' ');
        }
        sb.append("fund latest market news policy industry");
        return sb.toString();
    }

    private String safeTrim(String value) {
        return value == null ? "" : value.trim();
    }
}
