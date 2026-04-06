package com.fundadvisor.news.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.config.AppProperties;
import com.fundadvisor.news.dto.NewsResponse;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class NewsServiceTest {
    private static final Executor DIRECT_EXECUTOR = new Executor() {
        @Override
        public void execute(Runnable command) {
            command.run();
        }
    };

    @Test
    void buildNewsResponseShouldReturnEmptyPositionNewsWhenNoApiKey() {
        AppProperties appProperties = new AppProperties();
        appProperties.setTavilyApiKey("");
        TestNewsService service = new TestNewsService(mock(PositionMapper.class), appProperties);

        NewsResponse response = service.buildNewsResponse(Collections.singletonList(position("000001", "基金A")));

        assertThat(response.getPositionNews()).isEmpty();
    }

    @Test
    void buildNewsResponseShouldDeduplicatePositionNewsTitles() {
        AppProperties appProperties = new AppProperties();
        appProperties.setTavilyApiKey("test-key");
        TestNewsService service = new TestNewsService(mock(PositionMapper.class), appProperties);
        service.setPositionNews("000001", Arrays.asList(item("重复标题", "A"), item("唯一标题A", "A2")));
        service.setPositionNews("000002", Arrays.asList(item("重复标题", "B"), item("唯一标题B", "B2")));

        NewsResponse response = service.buildNewsResponse(Arrays.asList(position("000001", "基金A"), position("000002", "基金B")));

        assertThat(response.getPositionNews()).hasSize(3);
        assertThat(response.getPositionNews().get(0).getTitle()).isEqualTo("重复标题");
        assertThat(response.getPositionNews().get(1).getTitle()).isEqualTo("唯一标题A");
        assertThat(response.getPositionNews().get(2).getTitle()).isEqualTo("唯一标题B");
    }

    @Test
    void buildNewsResponseShouldContinueWhenOnePositionFails() {
        AppProperties appProperties = new AppProperties();
        appProperties.setTavilyApiKey("test-key");
        TestNewsService service = new TestNewsService(mock(PositionMapper.class), appProperties);
        service.failCode = "000001";
        service.setPositionNews("000002", Collections.singletonList(item("成功标题", "ok")));

        NewsResponse response = service.buildNewsResponse(Arrays.asList(position("000001", "基金A"), position("000002", "基金B")));

        assertThat(response.getPositionNews()).hasSize(1);
        assertThat(response.getPositionNews().get(0).getTitle()).isEqualTo("成功标题");
    }

    private PositionEntity position(String code, String name) {
        PositionEntity position = new PositionEntity();
        position.setCode(code);
        position.setName(name);
        position.setAssetType("cn_fund");
        position.setMarket("CN");
        return position;
    }

    private com.fundadvisor.news.dto.NewsItem item(String title, String summary) {
        com.fundadvisor.news.dto.NewsItem item = new com.fundadvisor.news.dto.NewsItem();
        item.setTitle(title);
        item.setSummary(summary);
        item.setSource("test");
        return item;
    }

    private static class TestNewsService extends NewsService {
        private final java.util.Map<String, java.util.List<com.fundadvisor.news.dto.NewsItem>> byCode = new java.util.LinkedHashMap<String, java.util.List<com.fundadvisor.news.dto.NewsItem>>();
        private String failCode;

        TestNewsService(PositionMapper positionMapper, AppProperties appProperties) {
            super(positionMapper, appProperties, new ObjectMapper(), DIRECT_EXECUTOR);
        }

        void setPositionNews(String code, List<com.fundadvisor.news.dto.NewsItem> items) {
            byCode.put(code, items);
        }

        @Override
        public NewsResponse buildNewsResponse(List<PositionEntity> positions) {
            return super.buildNewsResponse(positions);
        }

        @Override
        protected List<com.fundadvisor.news.dto.NewsItem> loadPositionNewsForPosition(PositionEntity position, String apiKey) {
            if (position != null && position.getCode() != null && position.getCode().equals(failCode)) {
                throw new RuntimeException("boom");
            }
            List<com.fundadvisor.news.dto.NewsItem> items = byCode.get(position == null ? "" : position.getCode());
            return items == null ? new java.util.ArrayList<com.fundadvisor.news.dto.NewsItem>() : items;
        }

        @Override
        protected List<com.fundadvisor.news.dto.NewsItem> getMarketNews() {
            return new java.util.ArrayList<com.fundadvisor.news.dto.NewsItem>();
        }
    }
}
