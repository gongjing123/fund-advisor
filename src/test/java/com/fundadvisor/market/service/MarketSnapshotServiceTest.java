package com.fundadvisor.market.service;

import com.fundadvisor.market.dto.SnapshotItem;
import com.fundadvisor.position.entity.PositionEntity;
import com.fundadvisor.position.mapper.PositionMapper;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class MarketSnapshotServiceTest {
    private static final Executor DIRECT_EXECUTOR = new Executor() {
        @Override
        public void execute(Runnable command) {
            command.run();
        }
    };

    @Test
    void buildSnapshotForCnFundEstimateShouldExposeEstimateSemantics() {
        StubCnMarketService cnMarketService = new StubCnMarketService();
        StubUsMarketService usMarketService = new StubUsMarketService();
        PositionEntity position = position("cn_fund", "CN", "000001", "测试基金", "CNY", 100d, 1.0d);
        Map<String, Object> marketData = new LinkedHashMap<String, Object>();
        marketData.put("name", "测试基金");
        marketData.put("latest_price_or_nav", 1.05d);
        marketData.put("day_change_pct", 1.25d);
        marketData.put("last_nav", 1.00d);
        marketData.put("last_nav_date", "2026-03-28");
        marketData.put("estimate_nav", 1.05d);
        marketData.put("data_source", "eastmoney_fund_estimate");
        marketData.put("value_type", "estimate_nav");
        marketData.put("change_type", "estimate_change");
        marketData.put("display_value_label", "预估净值");
        marketData.put("display_change_label", "预估涨跌");
        marketData.put("pricing_usable_for_trade", Boolean.TRUE);
        cnMarketService.snapshot = marketData;

        MarketSnapshotService service = new MarketSnapshotService(mock(PositionMapper.class), cnMarketService, usMarketService, DIRECT_EXECUTOR);

        SnapshotItem item = service.buildSnapshotForPosition(position);

        assertThat(item.getValueType()).isEqualTo("estimate_nav");
        assertThat(item.getChangeType()).isEqualTo("estimate_change");
        assertThat(item.getDisplayValueLabel()).isEqualTo("预估净值");
        assertThat(item.getPricingUsableForTrade()).isTrue();
        assertThat(item.getLatestPriceOrNav()).isCloseTo(1.05d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getLastNav()).isCloseTo(1.00d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getLastNavDate()).isEqualTo("2026-03-28");
        assertThat(item.getLastNavChangePct()).isNull();
        assertThat(item.getPositionAmount()).isCloseTo(100d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getPositionPnl()).isCloseTo(0d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getPositionReturnPct()).isCloseTo(0d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getDayChangePct()).isCloseTo(1.25d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getDayProfit()).isCloseTo(5d, org.assertj.core.data.Offset.offset(0.0001d));
    }

    @Test
    void buildSnapshotForCnFundSinglePointEstimateShouldHideDayChangeAndDayProfit() {
        StubCnMarketService cnMarketService = new StubCnMarketService();
        StubUsMarketService usMarketService = new StubUsMarketService();
        PositionEntity position = position("cn_fund", "CN", "000001", "测试基金", "CNY", 100d, 1.0d);
        Map<String, Object> marketData = new LinkedHashMap<String, Object>();
        marketData.put("name", "测试基金");
        marketData.put("latest_price_or_nav", 1.05d);
        marketData.put("day_change_pct", null);
        marketData.put("last_nav", 1.00d);
        marketData.put("last_nav_date", "2026-03-28");
        marketData.put("last_nav_change_pct", -1.23d);
        marketData.put("estimate_nav", 1.05d);
        marketData.put("data_source", "eastmoney_fund_estimate");
        marketData.put("value_type", "estimate_nav");
        marketData.put("change_type", "none");
        marketData.put("display_value_label", "预估净值");
        marketData.put("display_change_label", "暂无当日涨跌");
        marketData.put("pricing_usable_for_trade", Boolean.TRUE);
        cnMarketService.snapshot = marketData;

        MarketSnapshotService service = new MarketSnapshotService(mock(PositionMapper.class), cnMarketService, usMarketService, DIRECT_EXECUTOR);

        SnapshotItem item = service.buildSnapshotForPosition(position);

        assertThat(item.getValueType()).isEqualTo("estimate_nav");
        assertThat(item.getChangeType()).isEqualTo("none");
        assertThat(item.getLatestPriceOrNav()).isCloseTo(1.05d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getLastNav()).isCloseTo(1.00d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getLastNavDate()).isEqualTo("2026-03-28");
        assertThat(item.getLastNavChangePct()).isCloseTo(-1.23d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getDisplayChangeLabel()).isEqualTo("暂无当日涨跌");
        assertThat(item.getDayChangePct()).isNull();
        assertThat(item.getDayProfit()).isCloseTo(5d, org.assertj.core.data.Offset.offset(0.0001d));
    }

    @Test
    void buildSnapshotForCnFundOfficialNavShouldHideDayChangeAndDayProfit() {
        StubCnMarketService cnMarketService = new StubCnMarketService();
        StubUsMarketService usMarketService = new StubUsMarketService();
        PositionEntity position = position("cn_fund", "CN", "000002", "测试基金B", "CNY", 100d, 1.0d);
        Map<String, Object> marketData = new LinkedHashMap<String, Object>();
        marketData.put("name", "测试基金B");
        marketData.put("latest_price_or_nav", 0.98d);
        marketData.put("day_change_pct", null);
        marketData.put("last_nav", 0.98d);
        marketData.put("last_nav_date", "2026-03-28");
        marketData.put("data_source", "eastmoney_fund");
        marketData.put("value_type", "official_nav");
        marketData.put("change_type", "none");
        marketData.put("display_value_label", "上一净值");
        marketData.put("display_change_label", "暂无当日涨跌");
        marketData.put("pricing_usable_for_trade", Boolean.FALSE);
        cnMarketService.snapshot = marketData;

        MarketSnapshotService service = new MarketSnapshotService(mock(PositionMapper.class), cnMarketService, usMarketService, DIRECT_EXECUTOR);

        SnapshotItem item = service.buildSnapshotForPosition(position);

        assertThat(item.getValueType()).isEqualTo("official_nav");
        assertThat(item.getLastNav()).isCloseTo(0.98d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getLastNavDate()).isEqualTo("2026-03-28");
        assertThat(item.getLastNavChangePct()).isNull();
        assertThat(item.getPricingUsableForTrade()).isFalse();
        assertThat(item.getDayChangePct()).isNull();
        assertThat(item.getDayProfit()).isNull();
        assertThat(item.getPositionAmount()).isCloseTo(98d, org.assertj.core.data.Offset.offset(0.0001d));
    }

    @Test
    void buildSnapshotForUsEtfWithoutReliableMarketChangeShouldHideDayChangeAndDayProfit() {
        StubCnMarketService cnMarketService = new StubCnMarketService();
        StubUsMarketService usMarketService = new StubUsMarketService();
        PositionEntity position = position("us_etf", "US", "SPY", "SPY", "USD", 10d, 400d);
        Map<String, Object> marketData = new LinkedHashMap<String, Object>();
        marketData.put("name", "SPY");
        marketData.put("latest_price_or_nav", 410d);
        marketData.put("last_nav", 410d);
        marketData.put("last_nav_date", "2026-03-28");
        marketData.put("day_change_pct", null);
        marketData.put("data_source", "yahoo_finance");
        marketData.put("value_type", "quote_price");
        marketData.put("change_type", "none");
        marketData.put("display_value_label", "最新报价");
        marketData.put("display_change_label", "暂无当日涨跌");
        marketData.put("possibly_delayed", Boolean.TRUE);
        marketData.put("pricing_usable_for_trade", Boolean.TRUE);
        usMarketService.snapshot = marketData;

        MarketSnapshotService service = new MarketSnapshotService(mock(PositionMapper.class), cnMarketService, usMarketService, DIRECT_EXECUTOR);

        SnapshotItem item = service.buildSnapshotForPosition(position);

        assertThat(item.getValueType()).isEqualTo("quote_price");
        assertThat(item.getChangeType()).isEqualTo("none");
        assertThat(item.getPossiblyDelayed()).isTrue();
        assertThat(item.getPricingUsableForTrade()).isTrue();
        assertThat(item.getLastNav()).isCloseTo(410d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getLastNavDate()).isEqualTo("2026-03-28");
        assertThat(item.getLastNavChangePct()).isNull();
        assertThat(item.getDayChangePct()).isNull();
        assertThat(item.getDayProfit()).isNull();
    }

    @Test
    void buildSnapshotForUsEtfWithReliableMarketChangeShouldKeepDayProfit() {
        StubCnMarketService cnMarketService = new StubCnMarketService();
        StubUsMarketService usMarketService = new StubUsMarketService();
        PositionEntity position = position("us_etf", "US", "SPY", "SPY", "USD", 10d, 400d);
        Map<String, Object> marketData = new LinkedHashMap<String, Object>();
        marketData.put("name", "SPY");
        marketData.put("latest_price_or_nav", 410d);
        marketData.put("last_nav", 410d);
        marketData.put("last_nav_date", "2026-03-28");
        marketData.put("day_change_pct", 0.75d);
        marketData.put("data_source", "yahoo_finance");
        marketData.put("value_type", "quote_price");
        marketData.put("change_type", "market_change");
        marketData.put("display_value_label", "最新报价");
        marketData.put("display_change_label", "当日涨跌");
        marketData.put("possibly_delayed", Boolean.TRUE);
        marketData.put("pricing_usable_for_trade", Boolean.TRUE);
        usMarketService.snapshot = marketData;

        MarketSnapshotService service = new MarketSnapshotService(mock(PositionMapper.class), cnMarketService, usMarketService, DIRECT_EXECUTOR);

        SnapshotItem item = service.buildSnapshotForPosition(position);

        assertThat(item.getValueType()).isEqualTo("quote_price");
        assertThat(item.getChangeType()).isEqualTo("market_change");
        assertThat(item.getPossiblyDelayed()).isTrue();
        assertThat(item.getPricingUsableForTrade()).isTrue();
        assertThat(item.getLastNav()).isCloseTo(410d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getLastNavDate()).isEqualTo("2026-03-28");
        assertThat(item.getLastNavChangePct()).isCloseTo(0.75d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getDayChangePct()).isCloseTo(0.75d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getDayProfit()).isNotNull();
    }

    @Test
    void buildSnapshotForFailureShouldFallbackToCost() {
        PositionEntity position = position("cn_fund", "CN", "000003", "失败基金", "CNY", 50d, 2d);
        CnMarketService cnMarketService = mock(CnMarketService.class);
        when(cnMarketService.getMarketSnapshot("cn_fund", "000003", "失败基金")).thenThrow(new RuntimeException("boom"));

        MarketSnapshotService service = new MarketSnapshotService(mock(PositionMapper.class), cnMarketService, mock(UsMarketService.class), DIRECT_EXECUTOR);

        SnapshotItem item = service.buildSnapshotForPosition(position);

        assertThat(item.getValueType()).isEqualTo("fallback_cost");
        assertThat(item.getLastNav()).isNull();
        assertThat(item.getLastNavDate()).isNull();
        assertThat(item.getLastNavChangePct()).isNull();
        assertThat(item.getPricingUsableForTrade()).isFalse();
        assertThat(item.getDayChangePct()).isNull();
        assertThat(item.getDayProfit()).isNull();
        assertThat(item.getLatestPriceOrNav()).isEqualTo(2d);
    }

    @Test
    void buildSnapshotForPositionShouldRecalculatePositionMetricsForDifferentHoldingsUsingSameCacheEntry() {
        CnMarketService cnMarketService = mock(CnMarketService.class);
        when(cnMarketService.getMarketSnapshot("cn_fund", "000001", "Fund-A")).thenReturn(cnFundSnapshot(10d));

        MarketSnapshotService service = new MarketSnapshotService(mock(PositionMapper.class), cnMarketService, mock(UsMarketService.class), DIRECT_EXECUTOR);

        PositionEntity first = position("cn_fund", "CN", "000001", "Fund-A", "CNY", 100d, 8d);
        SnapshotItem firstSnapshot = service.buildSnapshotForPosition(first);
        assertThat(firstSnapshot.getPositionAmount()).isEqualTo(900d);
        assertThat(firstSnapshot.getPositionPnl()).isEqualTo(100d);
        assertThat(firstSnapshot.getDayProfit()).isEqualTo(100d);

        PositionEntity second = position("cn_fund", "CN", "000001", "Fund-A", "CNY", 200d, 9d);
        SnapshotItem secondSnapshot = service.buildSnapshotForPosition(second);
        assertThat(secondSnapshot.getPositionAmount()).isEqualTo(1800d);
        assertThat(secondSnapshot.getPositionPnl()).isEqualTo(0d);
        assertThat(secondSnapshot.getDayProfit()).isEqualTo(200d);
        assertThat(secondSnapshot.getUnits()).isEqualTo(200d);
        assertThat(secondSnapshot.getAvgCost()).isEqualTo(9d);

        verify(cnMarketService, times(1)).getMarketSnapshot("cn_fund", "000001", "Fund-A");
    }

    @Test
    void buildSnapshotForUsEtfShouldHideDayProfitWhenDayChangeIsNegativeHundred() {
        StubCnMarketService cnMarketService = new StubCnMarketService();
        StubUsMarketService usMarketService = new StubUsMarketService();
        PositionEntity position = position("us_etf", "US", "SPY", "SPY", "USD", 10d, 100d);
        Map<String, Object> marketData = new LinkedHashMap<String, Object>();
        marketData.put("name", "SPY");
        marketData.put("latest_price_or_nav", 1d);
        marketData.put("day_change_pct", -100d);
        marketData.put("value_type", "latest_price");
        marketData.put("change_type", "market_change");
        marketData.put("pricing_usable_for_trade", Boolean.TRUE);
        usMarketService.snapshot = marketData;

        MarketSnapshotService service = new MarketSnapshotService(mock(PositionMapper.class), cnMarketService, usMarketService, DIRECT_EXECUTOR);

        SnapshotItem item = service.buildSnapshotForPosition(position);

        assertThat(item.getDayChangePct()).isCloseTo(-100d, org.assertj.core.data.Offset.offset(0.0001d));
        assertThat(item.getDayProfit()).isNull();
    }

    private Map<String, Object> cnFundSnapshot(Double estimateNav) {
        Map<String, Object> data = new LinkedHashMap<String, Object>();
        data.put("name", "Fund-A");
        data.put("latest_price_or_nav", estimateNav);
        data.put("estimate_nav", estimateNav);
        data.put("last_nav", 9d);
        data.put("last_nav_date", "2026-04-01");
        data.put("last_nav_change_pct", 1.5d);
        data.put("day_change_pct", 11.11d);
        data.put("value_type", "estimate_nav");
        data.put("change_type", "estimate_change");
        data.put("pricing_usable_for_trade", false);
        return data;
    }

    private PositionEntity position(String assetType, String market, String code, String name, String currency, Double units, Double avgCost) {
        PositionEntity position = new PositionEntity();
        position.setId(1L);
        position.setAssetType(assetType);
        position.setMarket(market);
        position.setCode(code);
        position.setName(name);
        position.setCurrency(currency);
        position.setUnits(units);
        position.setAvgCost(avgCost);
        return position;
    }

    private static class StubCnMarketService extends CnMarketService {
        private Map<String, Object> snapshot = new LinkedHashMap<String, Object>();

        StubCnMarketService() {
            super(null, null, null);
        }

        @Override
        public Map<String, Object> getMarketSnapshot(String assetType, String code, String name) {
            return snapshot;
        }
    }

    private static class StubUsMarketService extends UsMarketService {
        private Map<String, Object> snapshot = new LinkedHashMap<String, Object>();

        StubUsMarketService() {
            super(null, null);
        }

        @Override
        public Map<String, Object> getMarketSnapshot(String code, String name) {
            return snapshot;
        }
    }
}
