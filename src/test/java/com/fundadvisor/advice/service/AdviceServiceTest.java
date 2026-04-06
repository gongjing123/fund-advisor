package com.fundadvisor.advice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundadvisor.advice.dto.DailyAdviceResult;
import com.fundadvisor.advice.dto.NewPositionAdviceItem;
import com.fundadvisor.advice.mapper.AdviceReportMapper;
import com.fundadvisor.advice.mapper.AdviceTaskMapper;
import com.fundadvisor.integration.llm.LlmService;
import com.fundadvisor.market.service.CnMarketService;
import com.fundadvisor.market.service.MarketSnapshotService;
import com.fundadvisor.news.service.NewsService;
import com.fundadvisor.position.mapper.PositionMapper;
import com.fundadvisor.user.mapper.UserMapper;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class AdviceServiceTest {

    @Test
    void buildPromptShouldRequireCnOffExchangeFundsOnly() throws Exception {
        AdviceService service = service();

        String prompt = invokeBuildPrompt(service, new LinkedHashMap<String, Object>());

        assertThat(prompt).contains("对于 market=CN 的 new_position_advice，只能推荐普通用户无需证券开户、可在支付宝等场外渠道直接购买的公募基金；asset_type 必须为 cn_fund");
        assertThat(prompt).contains("严禁推荐中国 ETF、LOF、场内基金或任何需要证券账户才能买入的中国标的");
        assertThat(prompt).contains("如果中国候选里没有合适标的，宁可返回空数组，也不要凑数输出不合规建议");
    }

    @Test
    void buildPromptShouldBiasTowardShortTermSignals() throws Exception {
        AdviceService service = service();

        String prompt = invokeBuildPrompt(service, new LinkedHashMap<String, Object>());

        assertThat(prompt).contains("你是一位偏短线交易、强调节奏判断的基金与 ETF 投资顾问");
        assertThat(prompt).contains("day_change_pct、return_1w、return_1m、return_3m");
        assertThat(prompt).contains("market_leader_gainers");
        assertThat(prompt).contains("新增仓位建议应优先选择近期走势更强、新闻情绪更正面、且与市场热点或当日强势方向一致的候选");
    }

    @Test
    void mergeWithRuleResultShouldFilterInvalidCnEtfAndKeepUsEtf() throws Exception {
        AdviceService service = service();
        DailyAdviceResult llmResult = new DailyAdviceResult();
        llmResult.setNewPositionAdvice(Arrays.asList(
                newPosition("511010", "国债ETF", "CN", "cn_etf"),
                newPosition("008926", "泰康沪深300ETF联接A", "", ""),
                newPosition("SPY", "SPDR S&P 500 ETF", "US", "us_etf")
        ));

        DailyAdviceResult ruleResult = new DailyAdviceResult();
        ruleResult.setNewPositionAdvice(Arrays.asList(
                newPosition("008926", "泰康沪深300ETF联接A", "CN", "cn_fund"),
                newPosition("SPY", "SPDR S&P 500 ETF", "US", "us_etf")
        ));
        ruleResult.setOverallMarketView("规则视角");

        List<Map<String, Object>> candidates = Arrays.asList(
                candidate("008926", "泰康沪深300ETF联接A", "CN", "cn_fund"),
                candidate("SPY", "SPDR S&P 500 ETF", "US", "us_etf")
        );

        DailyAdviceResult merged = invokeMergeWithRuleResult(service, llmResult, ruleResult, candidates);

        List<NewPositionAdviceItem> items = merged.getNewPositionAdvice();
        assertThat(codes(items)).containsExactly("008926", "SPY");
        assertThat(items.get(0).getMarket()).isEqualTo("CN");
        assertThat(items.get(0).getAssetType()).isEqualTo("cn_fund");
        assertThat(items.get(1).getMarket()).isEqualTo("US");
        assertThat(items.get(1).getAssetType()).isEqualTo("us_etf");
    }

    @Test
    void mergeWithRuleResultShouldFilterRuleFallbackWhenLlmResultIsNull() throws Exception {
        AdviceService service = service();

        DailyAdviceResult ruleResult = new DailyAdviceResult();
        ruleResult.setNewPositionAdvice(Arrays.asList(
                newPosition("511010", "国债ETF", "CN", "cn_etf"),
                newPosition("008926", "泰康沪深300ETF联接A", "CN", "cn_fund"),
                newPosition("SPY", "SPDR S&P 500 ETF", "US", "us_etf")
        ));

        List<Map<String, Object>> candidates = Arrays.asList(
                candidate("008926", "泰康沪深300ETF联接A", "CN", "cn_fund"),
                candidate("SPY", "SPDR S&P 500 ETF", "US", "us_etf")
        );

        DailyAdviceResult merged = invokeMergeWithRuleResult(service, null, ruleResult, candidates);

        assertThat(codes(merged.getNewPositionAdvice())).containsExactly("008926", "SPY");
    }

    private AdviceService service() {
        Executor executor = new Executor() {
            @Override
            public void execute(Runnable command) {
            }
        };
        return new AdviceService(
                mock(AdviceTaskMapper.class),
                mock(AdviceReportMapper.class),
                mock(PositionMapper.class),
                mock(UserMapper.class),
                mock(MarketSnapshotService.class),
                mock(CnMarketService.class),
                mock(NewsService.class),
                new AdviceRuleEngine(),
                mock(LlmService.class),
                new ObjectMapper(),
                executor
        );
    }

    private String invokeBuildPrompt(AdviceService service, Map<String, Object> inputSnapshot) throws Exception {
        Method method = AdviceService.class.getDeclaredMethod("buildPrompt", Map.class);
        method.setAccessible(true);
        return (String) method.invoke(service, inputSnapshot);
    }

    private DailyAdviceResult invokeMergeWithRuleResult(AdviceService service,
                                                        DailyAdviceResult llmResult,
                                                        DailyAdviceResult ruleResult,
                                                        List<Map<String, Object>> candidates) throws Exception {
        Method method = AdviceService.class.getDeclaredMethod("mergeWithRuleResult", DailyAdviceResult.class, DailyAdviceResult.class, List.class);
        method.setAccessible(true);
        return (DailyAdviceResult) method.invoke(service, llmResult, ruleResult, candidates);
    }

    private NewPositionAdviceItem newPosition(String code, String name, String market, String assetType) {
        NewPositionAdviceItem item = new NewPositionAdviceItem();
        item.setCode(code);
        item.setName(name);
        item.setMarket(market);
        item.setAssetType(assetType);
        item.setRationale("test");
        item.setSuggestedPosition("5%-10%");
        item.setRiskWarning("risk");
        item.setScore(80d);
        return item;
    }

    private Map<String, Object> candidate(String code, String name, String market, String assetType) {
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("code", code);
        item.put("name", name);
        item.put("market", market);
        item.put("asset_type", assetType);
        return item;
    }

    private List<String> codes(List<NewPositionAdviceItem> items) {
        List<String> codes = new ArrayList<String>();
        for (NewPositionAdviceItem item : items) {
            if (item != null) {
                codes.add(item.getCode());
            }
        }
        return codes;
    }
}
