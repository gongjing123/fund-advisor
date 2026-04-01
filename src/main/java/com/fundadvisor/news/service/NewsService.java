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
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class NewsService {
    private static final Logger log = LoggerFactory.getLogger(NewsService.class);
    private static final List<String> BULLISH_KEYWORDS = Arrays.asList(
            "上涨", "走强", "拉升", "反弹", "回暖", "修复", "创新高", "突破", "增持", "看多", "利好", "超预期", "高增长", "盈利改善", "降准", "降息"
    );
    private static final List<String> BEARISH_KEYWORDS = Arrays.asList(
            "下跌", "走弱", "回落", "跳水", "承压", "回撤", "新低", "减持", "看空", "利空", "低于预期", "亏损", "风险", "波动加大", "违约", "衰退"
    );
    private final PositionMapper positionMapper;
    private final AppProperties appProperties;
    private final WebClient webClient;
    private final ObjectMapper objectMapper;

    public NewsService(PositionMapper positionMapper, AppProperties appProperties, ObjectMapper objectMapper) {
        this.positionMapper = positionMapper;
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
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
    private List<NewsItem> getMarketNews() {
        try {
            String url = "https://www.cls.cn/nodeapi/telegraphList";
            String body = webClient.get().uri(url)
                    .header("User-Agent", "Mozilla/5.0")
                    .retrieve().bodyToMono(String.class)
                    .block(Duration.ofSeconds(20));
            if (body == null) return new ArrayList<NewsItem>();

            JsonNode root = objectMapper.readTree(body);
            JsonNode data = root.path("data");
            JsonNode rollData = data.path("roll_data");
            if (!rollData.isArray()) {
                // 尝试其他路径
                rollData = data;
                if (!rollData.isArray()) return new ArrayList<NewsItem>();
            }

            List<NewsItem> items = new ArrayList<NewsItem>();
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
            return items;
        } catch (Exception e) {
            log.warn("Failed to get market news from CLS", e);
            return new ArrayList<NewsItem>();
        }
    }

    /**
     * 获取持仓相关新闻（通过Tavily API）
     */
    private List<NewsItem> getPositionNews(List<PositionEntity> positions) {
        String apiKey = appProperties.getTavilyApiKey();
        if (apiKey == null || apiKey.trim().isEmpty()) {
            return new ArrayList<NewsItem>();
        }

        List<NewsItem> allItems = new ArrayList<NewsItem>();
        Set<String> seenTitles = new HashSet<String>();
        int limit = Math.min(positions.size(), 5);

        for (int i = 0; i < limit; i++) {
            PositionEntity position = positions.get(i);
            try {
                String query = position.getName() + " " + position.getCode() + " ETF fund latest market news";

                Map<String, Object> requestBody = new LinkedHashMap<String, Object>();
                requestBody.put("query", query);
                requestBody.put("search_depth", "basic");
                requestBody.put("topic", "news");
                requestBody.put("max_results", 2);

                String responseBody = webClient.post()
                        .uri("https://api.tavily.com/search")
                        .header("Content-Type", "application/json")
                        .header("Authorization", "Bearer " + apiKey)
                        .bodyValue(objectMapper.writeValueAsString(requestBody))
                        .retrieve().bodyToMono(String.class)
                        .block(Duration.ofSeconds(10));

                if (responseBody == null) continue;

                JsonNode root = objectMapper.readTree(responseBody);
                JsonNode results = root.path("results");
                if (!results.isArray()) continue;

                for (JsonNode result : results) {
                    String title = result.path("title").asText("");
                    if (title.isEmpty() || seenTitles.contains(title)) continue;
                    seenTitles.add(title);

                    NewsItem item = new NewsItem();
                    item.setTitle(title);
                    item.setSummary(truncate(result.path("content").asText(""), 220));
                    item.setUrl(result.path("url").asText(""));
                    item.setSource("Tavily");
                    item.setSentiment(classifySentiment(item.getTitle(), item.getSummary()));
                    item.setRelatedCodes(Collections.singletonList(position.getCode()));
                    allItems.add(item);
                }
            } catch (Exception e) {
                log.warn("Failed to get position news for code={}", position.getCode(), e);
            }
        }
        return allItems;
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
}
