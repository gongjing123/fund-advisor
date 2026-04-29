package com.fundadvisor.market.service;

import com.fundadvisor.config.AppProperties;
import com.fundadvisor.integration.llm.LlmService;
import com.fundadvisor.market.dto.BottomCandidatesResponse;
import com.fundadvisor.market.dto.CnFundEstimateRaw;
import com.fundadvisor.market.dto.DailyLeaderItem;
import com.fundadvisor.market.dto.DailyValuePoint;
import com.fundadvisor.news.dto.NewsItem;
import com.fundadvisor.news.service.NewsService;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BottomFishingServiceTest {
    private static final Executor DIRECT_EXECUTOR = new Executor() {
        @Override
        public void execute(Runnable command) {
            command.run();
        }
    };

    @Test
    void listBottomCandidatesShouldReturnRuleCandidatesWhenAiDisabled() {
        StubCnMarketService cnMarketService = new StubCnMarketService();
        cnMarketService.setUniverse(Arrays.asList(
                leader("000001", "回撤基金A", -2.5d),
                leader("000002", "普通基金B", -0.3d)
        ));
        cnMarketService.setSeries("000001", descendingSeries(1.00d, 0.94d, 12));
        cnMarketService.setSeries("000002", mixedSeries(1.00d, 1.002d, 0.999d, 1.001d, 1.000d, 1.003d, 1.001d, 1.004d, 1.002d, 1.004d, 1.003d, 1.002d));

        StubNewsService newsService = new StubNewsService();
        newsService.setTopicNews("000001", Arrays.asList(
                news("政策支持基金板块修复", "行业政策继续扶持，资金预期回暖", "bullish"),
                news("基金阶段回撤后迎来反弹预期", "短线情绪修复", "bullish")
        ));
        newsService.setMarketNews(Collections.singletonList(
                news("国务院释放稳增长信号", "政策偏利好", "bullish")
        ));

        AppProperties appProperties = new AppProperties();
        appProperties.setOpenaiApiKey("");
        appProperties.setAnthropicApiKey("");
        BottomFishingService service = new BottomFishingService(cnMarketService, newsService, mock(LlmService.class), appProperties);

        BottomCandidatesResponse response = service.listBottomCandidates();

        assertThat(response.isRulesOnly()).isTrue();
        assertThat(response.isAiEnabled()).isFalse();
        assertThat(response.getItems()).hasSize(1);
        assertThat(response.getItems().get(0).getCode()).isEqualTo("000001");
        assertThat(response.getItems().get(0).getConsecutiveDownDays()).isGreaterThanOrEqualTo(3);
        assertThat(response.getItems().get(0).getPolicyNewsCount()).isGreaterThanOrEqualTo(1);
        assertThat(response.getItems().get(0).isRulesOnly()).isTrue();
    }

    @Test
    void listBottomCandidatesShouldApplyAiResultWhenAvailable() {
        StubCnMarketService cnMarketService = new StubCnMarketService();
        cnMarketService.setUniverse(Collections.singletonList(leader("000001", "回撤基金A", -2.5d)));
        cnMarketService.setSeries("000001", descendingSeries(1.00d, 0.92d, 15));

        StubNewsService newsService = new StubNewsService();
        newsService.setTopicNews("000001", Collections.singletonList(
                news("政策支持基金板块修复", "行业政策继续扶持，资金预期回暖", "bullish")
        ));
        newsService.setMarketNews(Collections.singletonList(
                news("国务院释放稳增长信号", "政策偏利好", "bullish")
        ));

        AppProperties appProperties = new AppProperties();
        appProperties.setOpenaiApiKey("test-key");
        LlmService llmService = mock(LlmService.class);
        Map<String, Object> raw = new LinkedHashMap<String, Object>();
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("code", "000001");
        item.put("score", 82);
        item.put("verdict", "可抄底");
        item.put("reason", "连续回撤后出现政策催化");
        item.put("risk_note", "若后续政策兑现不及预期可能继续震荡");
        item.put("timing_note", "适合小仓位分批试探");
        item.put("news_summary", "政策利好与情绪修复共振");
        raw.put("items", Collections.singletonList(item));
        when(llmService.generateJson(anyString(), any(LlmService.LlmStreamListener.class))).thenReturn(raw);

        BottomFishingService service = new BottomFishingService(cnMarketService, newsService, llmService, appProperties);

        BottomCandidatesResponse response = service.listBottomCandidates();

        assertThat(response.isRulesOnly()).isFalse();
        assertThat(response.getItems()).hasSize(1);
        assertThat(response.getItems().get(0).isRulesOnly()).isFalse();
        assertThat(response.getItems().get(0).getAiVerdict()).isEqualTo("可抄底");
        assertThat(response.getItems().get(0).getAiReason()).contains("政策催化");
        assertThat(response.getItems().get(0).getAiScore()).isEqualTo(82d);
    }

    @Test
    void listBottomCandidatesShouldFallbackToRulesWhenAiFails() {
        StubCnMarketService cnMarketService = new StubCnMarketService();
        cnMarketService.setUniverse(Collections.singletonList(leader("000001", "回撤基金A", -2.5d)));
        cnMarketService.setSeries("000001", descendingSeries(1.00d, 0.92d, 15));

        StubNewsService newsService = new StubNewsService();
        newsService.setTopicNews("000001", Collections.singletonList(
                news("政策支持基金板块修复", "行业政策继续扶持，资金预期回暖", "bullish")
        ));
        newsService.setMarketNews(Collections.singletonList(
                news("国务院释放稳增长信号", "政策偏利好", "bullish")
        ));

        AppProperties appProperties = new AppProperties();
        appProperties.setOpenaiApiKey("test-key");
        LlmService llmService = mock(LlmService.class);
        when(llmService.generateJson(anyString(), any(LlmService.LlmStreamListener.class)))
                .thenThrow(new RuntimeException("LLM error"));

        BottomFishingService service = new BottomFishingService(cnMarketService, newsService, llmService, appProperties);

        BottomCandidatesResponse response = service.listBottomCandidates();

        assertThat(response.isRulesOnly()).isTrue();
        assertThat(response.getMessage()).contains("规则筛选");
        assertThat(response.getItems()).hasSize(1);
        assertThat(response.getItems().get(0).isRulesOnly()).isTrue();
        assertThat(response.getItems().get(0).getAiVerdict()).isNull();
    }

    private static DailyLeaderItem leader(String code, String name, Double changePct) {
        DailyLeaderItem item = new DailyLeaderItem();
        item.setCode(code);
        item.setName(name);
        item.setMarket("CN");
        item.setAssetTag("混合型");
        item.setLatestPrice(0.95d);
        item.setChangePct(changePct);
        item.setTradeDate("2026-04-10 14:30:00");
        return item;
    }

    private static List<DailyValuePoint> descendingSeries(double start, double end, int points) {
        List<DailyValuePoint> series = new ArrayList<DailyValuePoint>();
        if (points <= 1) {
            series.add(new DailyValuePoint(LocalDate.of(2026, 3, 1), end));
            return series;
        }
        double step = (start - end) / (points - 1);
        for (int i = 0; i < points; i++) {
            series.add(new DailyValuePoint(LocalDate.of(2026, 3, 1).plusDays(i), start - step * i));
        }
        return series;
    }

    private static List<DailyValuePoint> mixedSeries(double... values) {
        List<DailyValuePoint> series = new ArrayList<DailyValuePoint>();
        for (int i = 0; i < values.length; i++) {
            series.add(new DailyValuePoint(LocalDate.of(2026, 3, 1).plusDays(i), values[i]));
        }
        return series;
    }

    private static NewsItem news(String title, String summary, String sentiment) {
        NewsItem item = new NewsItem();
        item.setTitle(title);
        item.setSummary(summary);
        item.setSentiment(sentiment);
        item.setSource("test");
        return item;
    }

    private static class StubCnMarketService extends CnMarketService {
        private final Map<String, List<DailyValuePoint>> seriesByCode = new HashMap<String, List<DailyValuePoint>>();
        private List<DailyLeaderItem> universe = new ArrayList<DailyLeaderItem>();

        StubCnMarketService() {
            super(new com.fasterxml.jackson.databind.ObjectMapper(), mock(CnFundEstimateSampleService.class), null);
        }

        void setUniverse(List<DailyLeaderItem> universe) {
            this.universe = universe;
        }

        void setSeries(String code, List<DailyValuePoint> series) {
            seriesByCode.put(code, series);
        }

        @Override
        public List<DailyLeaderItem> listOpenFundUniverse() {
            return new ArrayList<DailyLeaderItem>(universe);
        }

        @Override
        public List<DailyValuePoint> getCnFundDailyValueSeries(String code) {
            List<DailyValuePoint> series = seriesByCode.get(code);
            return series == null ? new ArrayList<DailyValuePoint>() : new ArrayList<DailyValuePoint>(series);
        }
    }

    private static class StubNewsService extends NewsService {
        private final Map<String, List<NewsItem>> topicNewsByCode = new HashMap<String, List<NewsItem>>();
        private List<NewsItem> marketNews = new ArrayList<NewsItem>();

        StubNewsService() {
            super(mock(com.fundadvisor.position.mapper.PositionMapper.class), new AppProperties(), new com.fasterxml.jackson.databind.ObjectMapper(), DIRECT_EXECUTOR);
        }

        void setTopicNews(String code, List<NewsItem> items) {
            topicNewsByCode.put(code, items);
        }

        void setMarketNews(List<NewsItem> items) {
            marketNews = items;
        }

        @Override
        public List<NewsItem> getTopicNews(String name, String code) {
            List<NewsItem> items = topicNewsByCode.get(code);
            return items == null ? new ArrayList<NewsItem>() : new ArrayList<NewsItem>(items);
        }

        @Override
        public List<NewsItem> getMarketNews() {
            return new ArrayList<NewsItem>(marketNews);
        }
    }
}
